import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            String[] splitInput = input.split(" ");
            String command = splitInput[0];

            // 1. Handle 'exit' builtin
            if (command.equals("exit")) {
                break;
            }

            // 2. Handle 'echo' builtin
            else if (command.equals("echo")) {
                String arguments = input.substring(5);
                System.out.println(arguments);
            }

            // 3. Handle 'pwd' builtin
            else if (command.equals("pwd")) {
                // Get and print the absolute path of the current directory
                String currentDir = Path.of("").toAbsolutePath().toString();
                System.out.println(currentDir);
            }

            // 4. Handle 'type' builtin
            else if (command.equals("type")) {
                String arg = input.substring(5).trim();
                
                // Add 'pwd' to the list of known builtins
                if (arg.equals("echo") || arg.equals("exit") || arg.equals("type") || arg.equals("pwd")) {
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

            // 5. Handle external program execution
            else {
                String executablePath = findInPath(command);
                if (executablePath != null) {
                    List<String> commandList = new ArrayList<>();
                    commandList.add(command); 
                    for (int i = 1; i < splitInput.length; i++) {
                        commandList.add(splitInput[i]);
                    }

                    ProcessBuilder pb = new ProcessBuilder(commandList);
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