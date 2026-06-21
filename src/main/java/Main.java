import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // 1. Display the prompt (keep the code from the previous stage)
        System.out.print("$ ");
        System.out.flush();

        // 2. Read the user's input
        Scanner scanner = new Scanner(System.in);
        String input = scanner.nextLine();

        // 3. Print the error message format
        System.out.println(input + ": command not found");
    }
}