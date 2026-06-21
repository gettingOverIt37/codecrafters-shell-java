import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        // Infinite loop to keep the REPL running
        while (true) {
            // 1. Print the prompt
            System.out.print("$ ");
            System.out.flush();

            // 2. Wait for user input
            String input = scanner.nextLine();

            // 3. Print the error message format
            System.out.println(input + ": command not found");
        }
    }
}