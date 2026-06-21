import java.io.File;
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
        // Save the original system out stream so we can restore it after redirections
        PrintStream originalOut = System.out;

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

            // --- REDIRECTION LOGIC ---
            String redirectFile = null;
            int redirectIndex = -1;

            // Check if '>' or '1>' is present in the arguments list
            for (int i = 0; i < argsList.size(); i++) {
                String arg = argsList.get(i);
                if (arg.equals(">") || arg.equals("1>")) {
                    redirectIndex = i;
                    if (i + 1 < argsList.size()) {
                        redirectFile = argsList.get(i + 1);
                    }
                    break;
                }
            }

            // If a redirect operator was found, trim the arguments to exclude the operator and file path
            if (redirectIndex != -1) {
                if (redirectFile != null) {
                    // Resolve file target path relative to currentDir if it's relative
                    Path targetFile = currentDir.resolve(redirectFile).normalize();
                    // Ensure parent directories exist
                    if (targetFile.getParent() != null) {
                        Files.createDirectories(targetFile.getParent());
                    }
                    // Redirect Java's System.out to the target file
                    PrintStream fileOut = new PrintStream(targetFile.toFile());
                    System.setOut(fileOut);
                }
                // Keep only the arguments before the redirection operator
                argsList = new ArrayList<>(argsList.subList(0, redirectIndex));
            }

            if (argsList.isEmpty()) {
                // Restore stream and continue if there's no command left
                System.setOut(originalOut);
                continue;
            }

            String command = argsList.get(0);

            // 1. Handle 'exit' builtin
            if (command.equals("exit")) {
                break;
            }

            // 2. Handle 'echo' builtin
            else if (command.equals("echo")) {
                List<String> echoArgs = argsList.subList(1, argsList.size());
                System.out.println(String.join(" ", echoArgs));
            }

            // 3. Handle 'pwd' builtin
            else if (command.equals("pwd")) {
                System.out.println(currentDir.toString());
            }

            // 4. Handle 'cd' builtin
            else if (command.equals("cd")) {
                if (argsList.size() < 2) {
                    System.setOut(originalOut);
                    continue;
                }
                String targetPathStr = argsList.get(1);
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
                    System.err.println("cd: " + targetPathStr + ": No such file or directory");
                }
            }

            // 5. Handle 'type' builtin
            else if (command.equals("type")) {
                if (argsList.size() < 2) {
                    System.setOut(originalOut);
                    continue;
                }
                String arg = argsList.get(1);
                
                if (arg.equals("echo") || arg.equals("exit") || arg.equals("type") || arg.equals("pwd") || arg.equals("cd")) {
                    System.out.println(arg + " is a shell builtin");
                } else {
                    String executablePath = findInPath(arg);
                    if (executablePath != null) {
                        System.out.println(arg + " is " + executablePath);
                    } else {
                        System.out.println(arg + ": not found");
                    }
                }
            }

            // 6. Handle external program execution
            else {
                String executablePath = findInPath(command);
                if (executablePath != null) {
                    List<String> commandList = new ArrayList<>(argsList);
                    commandList.set(0, executablePath);

                    ProcessBuilder pb = new ProcessBuilder(commandList);
                    pb.directory(currentDir.toFile());
                    
                    // Direct standard error to original terminal, but pipe stdout manually or let it inherit System.out context
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    if (redirectIndex != -1 && redirectFile != null) {
                        Path targetFile = currentDir.resolve(redirectFile).normalize();
                        pb.redirectOutput(targetFile.toFile());
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    Process process = pb.start();
                    process.waitFor();
                } else {
                    System.err.println(command + ": command not found");
                }
            }

            // ALWAYS reset standard output back to the terminal prompt stream
            if (System.out != originalOut) {
                System.out.close();
                System.setOut(originalOut);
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