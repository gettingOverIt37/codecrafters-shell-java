import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static Path currentDir = Path.of("").toAbsolutePath();

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            List<String> argsList = parseArguments(input);
            if (argsList.isEmpty()) {
                continue;
            }

            // --- REDIRECTION PARSING ---
            String redirectFile = null;
            String redirectErrFile = null;
            int redirectIndex = -1;
            int redirectErrIndex = -1;
            boolean isAppend = false;    // For stdout (>> / 1>>)
            boolean isErrAppend = false; // For stderr (2>>)

            for (int i = 0; i < argsList.size(); i++) {
                String arg = argsList.get(i);
                if (arg.equals(">>") || arg.equals("1>>")) {
                    redirectIndex = i;
                    isAppend = true;
                    if (i + 1 < argsList.size()) {
                        redirectFile = argsList.get(i + 1);
                    }
                    break;
                } else if (arg.equals(">") || arg.equals("1>")) {
                    redirectIndex = i;
                    isAppend = false;
                    if (i + 1 < argsList.size()) {
                        redirectFile = argsList.get(i + 1);
                    }
                    break;
                } else if (arg.equals("2>>")) {
                    redirectErrIndex = i;
                    isErrAppend = true;
                    if (i + 1 < argsList.size()) {
                        redirectErrFile = argsList.get(i + 1);
                    }
                    break;
                } else if (arg.equals("2>")) {
                    redirectErrIndex = i;
                    isErrAppend = false;
                    if (i + 1 < argsList.size()) {
                        redirectErrFile = argsList.get(i + 1);
                    }
                    break;
                }
            }

            // Extract core arguments before any redirection operator
            List<String> commandArgs = argsList;
            if (redirectIndex != -1) {
                commandArgs = new ArrayList<>(argsList.subList(0, redirectIndex));
            } else if (redirectErrIndex != -1) {
                commandArgs = new ArrayList<>(argsList.subList(0, redirectErrIndex));
            }

            if (commandArgs.isEmpty()) {
                continue;
            }

            String command = commandArgs.get(0);
            PrintStream outTarget = originalOut;
            PrintStream errTarget = originalErr;
            FileOutputStream fosOut = null;
            FileOutputStream fosErr = null;

            // Setup file target if stdout redirection is active
            if (redirectIndex != -1 && redirectFile != null) {
                Path targetFile = currentDir.resolve(redirectFile).normalize();
                if (targetFile.getParent() != null) {
                    Files.createDirectories(targetFile.getParent());
                }
                fosOut = new FileOutputStream(targetFile.toFile(), isAppend);
                outTarget = new PrintStream(fosOut);
            }

            // Setup file target if stderr redirection (overwrite or append) is active
            if (redirectErrIndex != -1 && redirectErrFile != null) {
                Path targetFile = currentDir.resolve(redirectErrFile).normalize();
                if (targetFile.getParent() != null) {
                    Files.createDirectories(targetFile.getParent());
                }
                fosErr = new FileOutputStream(targetFile.toFile(), isErrAppend);
                errTarget = new PrintStream(fosErr);
            }

            // 1. Handle 'exit' builtin
            if (command.equals("exit")) {
                if (fosOut != null) fosOut.close();
                if (fosErr != null) fosErr.close();
                break;
            }

            // 2. Handle 'echo' builtin
            else if (command.equals("echo")) {
                List<String> echoArgs = commandArgs.subList(1, commandArgs.size());
                outTarget.println(String.join(" ", echoArgs));
            }

            // 3. Handle 'pwd' builtin
            else if (command.equals("pwd")) {
                outTarget.println(currentDir.toString());
            }

            // 4. Handle 'cd' builtin
            else if (command.equals("cd")) {
                if (commandArgs.size() < 2) {
                    if (fosOut != null) fosOut.close();
                    if (fosErr != null) fosErr.close();
                    continue;
                }
                String targetPathStr = commandArgs.get(1);
                Path targetPath;

                if (targetPathStr.equals("~")) {
                    String homeEnv = System.getenv("HOME");
                    if (homeEnv == null) {
                        homeEnv = System.getenv("USERPROFILE");
                    }
                    targetPath = Path.of(homeEnv);
                } else if (targetPathStr.startsWith("/")) {
                    targetPath = Path.of(targetPathStr);
                } else {
                    targetPath = currentDir.resolve(targetPathStr).normalize();
                }

                if (Files.exists(targetPath) && Files.isDirectory(targetPath)) {
                    currentDir = targetPath.toAbsolutePath().normalize();
                } else {
                    errTarget.println("cd: " + targetPathStr + ": No such file or directory");
                }
            }

            // 5. Handle 'type' builtin
            else if (command.equals("type")) {
                if (commandArgs.size() < 2) {
                    if (fosOut != null) fosOut.close();
                    if (fosErr != null) fosErr.close();
                    continue;
                }
                String arg = commandArgs.get(1);
                
                if (arg.equals("echo") || arg.equals("exit") || arg.equals("type") || arg.equals("pwd") || arg.equals("cd")) {
                    outTarget.println(arg + " is a shell builtin");
                } else {
                    String executablePath = findInPath(arg);
                    if (executablePath != null) {
                        outTarget.println(arg + " is " + executablePath);
                    } else {
                        outTarget.println(arg + ": not found");
                    }
                }
            }

            // 6. Handle external program execution
            else {
                String executablePath = findInPath(command);
                if (executablePath != null) {
                    ProcessBuilder pb = new ProcessBuilder(commandArgs);
                    pb.directory(currentDir.toFile());
                    
                    // Handle stdout targeting
                    if (redirectIndex != -1 && redirectFile != null) {
                        Path targetFile = currentDir.resolve(redirectFile).normalize();
                        if (isAppend) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(targetFile.toFile()));
                        } else {
                            pb.redirectOutput(targetFile.toFile());
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    // Handle stderr targeting (Supports overwrite and append)
                    if (redirectErrIndex != -1 && redirectErrFile != null) {
                        Path targetFile = currentDir.resolve(redirectErrFile).normalize();
                        if (isErrAppend) {
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(targetFile.toFile()));
                        } else {
                            pb.redirectError(targetFile.toFile());
                        }
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    Process process = pb.start();
                    process.waitFor();
                } else {
                    errTarget.println(command + ": command not found");
                }
            }

            // Clean up streams safely
            if (fosOut != null) {
                outTarget.flush();
                fosOut.close();
            }
            if (fosErr != null) {
                errTarget.flush();
                fosErr.close();
            }
        }
    }

    private static List<String> parseArguments(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder currentArg = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean hasContent = false; 

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    i++; 
                    currentArg.append(input.charAt(i));
                    hasContent = true;
                }
            } 
            else if (c == '\\' && inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    char nextChar = input.charAt(i + 1);
                    if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                        currentArg.append(nextChar);
                        i++; 
                    } else {
                        currentArg.append(c); 
                    }
                    hasContent = true;
                } else {
                    currentArg.append(c);
                    hasContent = true;
                }
            } 
            else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                hasContent = true;
            } 
            else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                hasContent = true;
            } 
            else if (c == ' ' && !inSingleQuotes && !inDoubleQuotes) {
                if (currentArg.length() > 0 || hasContent) {
                    result.add(currentArg.toString());
                    currentArg.setLength(0);
                    hasContent = false;
                }
            } 
            else {
                currentArg.append(c);
            }
        }

        if (currentArg.length() > 0 || hasContent) {
            result.add(currentArg.toString());
        }

        return result;
    }

    private static String findInPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] directories = pathEnv.split(File.pathSeparator);
            for (String dir : directories) {
                Path fullPath = Path.of(dir, command);
                if (Files.exists(fullPath) && Files.isExecutable(fullPath)) {
                    return fullPath.toString();
                }
            }
        }
        return null;
    }
}