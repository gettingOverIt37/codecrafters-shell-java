import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static Path currentDir = Path.of("").toAbsolutePath();

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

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
                    System.out.println("cd: " + targetPathStr + ": No such file or directory");
                }
            }

            // 5. Handle 'type' builtin
            else if (command.equals("type")) {
                if (argsList.size() < 2) {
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

            // 6. Handle external program execution (e.g., cat)
            else {
                String executablePath = findInPath(command);
                if (executablePath != null) {
                    ProcessBuilder pb = new ProcessBuilder(argsList);
                    pb.directory(currentDir.toFile());
                    pb.inheritIO();
                    Process process = pb.start();
                    process.waitFor();
                } else {
                    System.out.println(command + ": command not found");
                }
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

            // 1. Backslashes OUTSIDE of all quotes
            if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    i++; 
                    currentArg.append(input.charAt(i));
                    hasContent = true;
                }
            } 
            // 2. Backslashes INSIDE double quotes
            else if (c == '\\' && inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    char nextChar = input.charAt(i + 1);
                    // Only escape if followed by ", \, $, `, or newline
                    if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                        currentArg.append(nextChar);
                        i++; // Skip the escaped character
                    } else {
                        currentArg.append(c); // Treat backslash literally
                    }
                    hasContent = true;
                } else {
                    currentArg.append(c);
                    hasContent = true;
                }
            } 
            // 3. Handle Single Quotes state
            else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                hasContent = true;
            } 
            // 4. Handle Double Quotes state
            else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                hasContent = true;
            } 
            // 5. Handle spaces breaking arguments outside quotes
            else if (c == ' ' && !inSingleQuotes && !inDoubleQuotes) {
                if (currentArg.length() > 0 || hasContent) {
                    result.add(currentArg.toString());
                    currentArg.setLength(0);
                    hasContent = false;
                }
            } 
            // 6. Regular characters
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