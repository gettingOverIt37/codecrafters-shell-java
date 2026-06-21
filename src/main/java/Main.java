import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String input = scanner.nextLine().trim();

            // Check if the command is "exit"
            if (input.equals("exit") || input.startsWith("exit ")) {
                break; // Break the loop to terminate the program cleanly
            }

            // If it's not a builtin command, handle it as an invalid command
            System.out.println(input + ": command not found");
        }
    }
}