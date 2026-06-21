import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // Uncomment this block to pass the first stage
        Scanner scanner = new Scanner(System.in);
        while (true) {
            System.out.print("$ ");
            System.out.flush();
            if (!scanner.hasNextLine()) {
                break;
            }
            String input = scanner.nextLine();
            if (input.isEmpty()) {
                continue;
            }
            // Split by whitespace to get the command name
            String command = input.trim().split("\\s+")[0];
            if (command.isEmpty()) {
                continue;
            }
            System.out.println(command + ": command not found");
        }
    }
}