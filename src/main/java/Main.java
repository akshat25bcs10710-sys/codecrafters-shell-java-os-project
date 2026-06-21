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
            // Split by whitespace to get the command name and arguments
            String[] parts = input.trim().split("\\s+");
            String command = parts[0];
            if (command.isEmpty()) {
                continue;
            }
            if (command.equals("exit")) {
                int exitCode = 0;
                if (parts.length > 1) {
                    try {
                        exitCode = Integer.parseInt(parts[1]);
                    } catch (NumberFormatException e) {
                        // ignore
                    }
                }
                System.exit(exitCode);
            }
            if (command.equals("echo")) {
                String result = String.join(" ", java.util.Arrays.copyOfRange(parts, 1, parts.length));
                System.out.println(result);
                continue;
            }
            if (command.equals("type")) {
                java.util.Set<String> builtins = java.util.Set.of("exit", "echo", "type");
                for (int i = 1; i < parts.length; i++) {
                    String target = parts[i];
                    if (builtins.contains(target)) {
                        System.out.println(target + " is a shell builtin");
                    } else {
                        System.out.println(target + ": not found");
                    }
                }
                continue;
            }
            System.out.println(command + ": command not found");
        }
    }
}