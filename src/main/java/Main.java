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

            String[] splitInput = input.split("\\s+");
            String command = splitInput[0];

            // 1. Handle 'exit' builtin
            if (command.equals("exit")) {
                break;
            }

            // 2. Handle 'echo' builtin
            else if (command.equals("echo")) {
                String arguments = input.substring(input.indexOf("echo") + 4).trim();
                System.out.println(arguments);
            }

            // 3. Handle 'pwd' builtin
            else if (command.equals("pwd")) {
                System.out.println(currentDir.toString());
            }

            // 4. Handle 'cd' builtin (Supports Absolute, Relative, and Home directory paths)
            else if (command.equals("cd")) {
                if (splitInput.length < 2) {
                    continue; 
                }
                String targetPathStr = splitInput[1];
                Path targetPath;

                // Handle the tilde (~) expansion for the home directory
                if (targetPathStr.equals("~")) {
                    String homeEnv = System.getenv("HOME");
                    if (homeEnv == null) {
                        // Fallback for Windows environments during local testing
                        homeEnv = System.getenv("USERPROFILE");
                    }
                    targetPath = Path.of(homeEnv);
                } 
                // Handle absolute paths
                else if (targetPathStr.startsWith("/")) {
                    targetPath = Path.of(targetPathStr);
                } 
                // Handle relative paths
                else {
                    targetPath = currentDir.resolve(targetPathStr).normalize();
                }

                // Verify if the calculated directory path actually exists
                if (Files.exists(targetPath) && Files.isDirectory(targetPath)) {
                    currentDir = targetPath.toAbsolutePath().normalize();
                } else {
                    System.out.println("cd: " + targetPathStr + ": No such file or directory");
                }
            }

            // 5. Handle 'type' builtin
            else if (command.equals("type")) {
                if (splitInput.length < 2) {
                    continue;
                }
                String arg = splitInput[1];
                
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
                    List<String> commandList = new ArrayList<>();
                    for (String part : splitInput) {
                        commandList.add(part);
                    }

                    ProcessBuilder pb = new ProcessBuilder(commandList);
                    pb.directory(currentDir.toFile());
                    pb.inheritIO(); 
                    Process process = pb.start();
                    process.waitFor(); 
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        }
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