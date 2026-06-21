import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String input = scanner.nextLine().trim();

            // 1. Handle 'exit' builtin
            if (input.equals("exit") || input.startsWith("exit ")) {
                break;
            }

            // 2. Handle 'echo' builtin
            else if (input.startsWith("echo ")) {
                String arguments = input.substring(5);
                System.out.println(arguments);
            }

            // 3. Handle 'type' builtin
            else if (input.startsWith("type ")) {
                String arg = input.substring(5).trim();
                
                // Check if the argument is a known builtin
                if (arg.equals("echo") || arg.equals("exit") || arg.equals("type")) {
                    System.out.println(arg + " is a shell builtin");
                } else {
                    System.out.println(arg + ": not found");
                }
            }

            // 4. Handle invalid commands
            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}