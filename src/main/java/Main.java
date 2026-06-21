import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String input = scanner.nextLine().trim();

            if (input.equals("exit") || input.startsWith("exit ")) {
                break;
            }

            else if (input.startsWith("echo ")) {
                String arguments = input.substring(5);
                System.out.println(arguments);
            }

            else if (input.startsWith("type ")) {
                String arg = input.substring(5).trim();
                
                // 1. Check if it's a builtin
                if (arg.equals("echo") || arg.equals("exit") || arg.equals("type")) {
                    System.out.println(arg + " is a shell builtin");
                } else {
                    // 2. Search for the executable in the PATH directories
                    String pathEnv = System.getenv("PATH");
                    boolean found = false;

                    if (pathEnv != null) {
                        // Split PATH using the OS-specific delimiter (':' on Linux/macOS, ';' on Windows)
                        String[] directories = pathEnv.split(File.pathSeparator);
                        
                        for (String dir : directories) {
                            Path fullPath = Path.of(dir, arg);
                            
                            // Check if file exists and is executable
                            if (Files.exists(fullPath) && Files.isExecutable(fullPath)) {
                                System.out.println(arg + " is " + fullPath);
                                found = true;
                                break;
                            }
                        }
                    }

                    // 3. If not found anywhere
                    if (!found) {
                        System.out.println(arg + ": not found");
                    }
                }
            }

            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}