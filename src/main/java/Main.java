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

            // Split input by spaces to separate the command from its arguments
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

            // 3. Handle 'type' builtin
            else if (command.equals("type")) {
                String arg = input.substring(5).trim();
                
                if (arg.equals("echo") || arg.equals("exit") || arg.equals("type")) {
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

            // 4. Handle external program execution
            else {
                String executablePath = findInPath(command);
                if (executablePath != null) {
                    // Reconstruct the full command array for ProcessBuilder
                    List<String> commandList = new ArrayList<>();
                    commandList.add(command); // Pass the command name directly
                    for (int i = 1; i < splitInput.length; i++) {
                        commandList.add(splitInput[i]);
                    }

                    // Start the process and redirect its output directly to our terminal
                    ProcessBuilder pb = new ProcessBuilder(commandList);
                    pb.inheritIO(); 
                    Process process = pb.start();
                    process.waitFor(); // Wait for the program to finish executing
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        }
    }

    // Helper method to look up an executable in the PATH environment variable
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