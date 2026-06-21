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
                // Extract everything after "echo " (5 characters)
                String arguments = input.substring(5);
                System.out.println(arguments);
            }

            // 3. Handle invalid commands
            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}