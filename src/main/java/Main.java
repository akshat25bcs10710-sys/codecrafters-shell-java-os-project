import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {
    public static void main(String[] args) throws Exception {
        String currentDirectory = System.getProperty("user.dir");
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
            List<String> parsedArgs = parseArguments(input);
            if (parsedArgs.isEmpty()) {
                continue;
            }
            Redirection redirection = extractRedirection(parsedArgs);
            String[] parts = redirection.args().toArray(new String[0]);
            if (parts.length == 0) {
                continue;
            }
            String command = parts[0];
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
                prepareStderrRedirection(redirection.stderrFile(), redirection.appendStderr());
                printLine(result, redirection.stdoutFile(), redirection.appendStdout());
                continue;
            }
            if (command.equals("type")) {
                prepareStderrRedirection(redirection.stderrFile(), redirection.appendStderr());
                Set<String> builtins = Set.of("exit", "echo", "type", "pwd", "cd", "jobs");
                List<String> outputLines = new ArrayList<>();
                for (int i = 1; i < parts.length; i++) {
                    String target = parts[i];
                    if (builtins.contains(target)) {
                        outputLines.add(target + " is a shell builtin");
                    } else {
                        String execPath = getExecutablePath(target);
                        if (execPath != null) {
                            outputLines.add(target + " is " + execPath);
                        } else {
                            outputLines.add(target + ": not found");
                        }
                    }
                }
                printLines(outputLines, redirection.stdoutFile(), redirection.appendStdout());
                continue;
            }
            if (command.equals("pwd")) {
                prepareStderrRedirection(redirection.stderrFile(), redirection.appendStderr());
                printLine(currentDirectory, redirection.stdoutFile(), redirection.appendStdout());
                continue;
            }
            if (command.equals("jobs")) {
                prepareStderrRedirection(redirection.stderrFile(), redirection.appendStderr());
                if (redirection.stdoutFile() != null) {
                    printLines(List.of(), redirection.stdoutFile(), redirection.appendStdout());
                }
                continue;
            }
            if (command.equals("cd")) {
                String pathArg = parts.length > 1 ? parts[1] : "~";
                String targetPath = pathArg;
                if (targetPath.equals("~")) {
                    targetPath = System.getenv("HOME");
                }
                Path target = resolvePath(targetPath, currentDirectory);
                    if (Files.isDirectory(target)) {
                        currentDirectory = target.toString();
                    } else {
                    printErrorLine("cd: " + pathArg + ": No such file or directory", redirection.stderrFile(), redirection.appendStderr());
                }
                continue;
            }
            String execPath = getExecutablePath(command);
            if (execPath != null) {
                try {
                    List<String> pbArgs = new ArrayList<>();
                    pbArgs.add("sh");
                    pbArgs.add("-c");
                    pbArgs.add("argv0=\"$1\"; shift; exec -a \"$argv0\" \"$@\"");
                    pbArgs.add("sh");
                    pbArgs.add(command);
                    pbArgs.add(execPath);
                    for (int i = 1; i < parts.length; i++) {
                        pbArgs.add(parts[i]);
                    }
                    ProcessBuilder pb = new ProcessBuilder(pbArgs);
                    pb.directory(new File(currentDirectory));
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                    if (redirection.stderrFile() != null) {
                        File stderrFile = new File(redirection.stderrFile());
                        if (redirection.appendStderr()) {
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(stderrFile));
                        } else {
                            pb.redirectError(stderrFile);
                        }
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    if (redirection.stdoutFile() != null) {
                        File stdoutFile = new File(redirection.stdoutFile());
                        if (redirection.appendStdout()) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(stdoutFile));
                        } else {
                            pb.redirectOutput(stdoutFile);
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                    Process process = pb.start();
                    process.waitFor();
                } catch (Exception e) {
                    printErrorLine(command + ": command not found", redirection.stderrFile(), redirection.appendStderr());
                }
                continue;
            }
            printErrorLine(command + ": command not found", redirection.stderrFile(), redirection.appendStderr());
        }
    }

    private record Redirection(List<String> args, String stdoutFile, boolean appendStdout, String stderrFile, boolean appendStderr) {}

    private static Redirection extractRedirection(List<String> parsedArgs) {
        List<String> args = new ArrayList<>();
        String stdoutFile = null;
        boolean appendStdout = false;
        String stderrFile = null;
        boolean appendStderr = false;
        for (int i = 0; i < parsedArgs.size(); i++) {
            String arg = parsedArgs.get(i);
            if ((arg.equals(">") || arg.equals("1>")) && i + 1 < parsedArgs.size()) {
                stdoutFile = parsedArgs.get(i + 1);
                appendStdout = false;
                i++;
            } else if ((arg.equals(">>") || arg.equals("1>>")) && i + 1 < parsedArgs.size()) {
                stdoutFile = parsedArgs.get(i + 1);
                appendStdout = true;
                i++;
            } else if (arg.equals("2>") && i + 1 < parsedArgs.size()) {
                stderrFile = parsedArgs.get(i + 1);
                appendStderr = false;
                i++;
            } else if (arg.equals("2>>") && i + 1 < parsedArgs.size()) {
                stderrFile = parsedArgs.get(i + 1);
                appendStderr = true;
                i++;
            } else {
                args.add(arg);
            }
        }
        return new Redirection(args, stdoutFile, appendStdout, stderrFile, appendStderr);
    }

    private static void printLine(String line, String stdoutFile, boolean append) throws Exception {
        printLines(List.of(line), stdoutFile, append);
    }

    private static void printLines(List<String> lines, String stdoutFile, boolean append) throws Exception {
        if (stdoutFile == null) {
            for (String line : lines) {
                System.out.println(line);
            }
            return;
        }
        try (PrintStream out = new PrintStream(new FileOutputStream(stdoutFile, append))) {
            for (String line : lines) {
                out.println(line);
            }
        }
    }

    private static void prepareStderrRedirection(String stderrFile, boolean append) throws Exception {
        if (stderrFile != null) {
            try (PrintStream ignored = new PrintStream(new FileOutputStream(stderrFile, append))) {
                // Create or truncate the target, matching shell redirection behavior.
            }
        }
    }

    private static void printErrorLine(String line, String stderrFile, boolean append) throws Exception {
        if (stderrFile == null) {
            System.out.println(line);
            return;
        }
        try (PrintStream err = new PrintStream(new FileOutputStream(stderrFile, append))) {
            err.println(line);
        }
    }

    private static String getExecutablePath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isEmpty()) {
            return null;
        }
        String[] dirs = pathEnv.split(File.pathSeparator);
        for (String dir : dirs) {
            if (dir.isEmpty()) {
                continue;
            }
            try {
                Path path = Paths.get(dir, command);
                if (Files.isRegularFile(path) && Files.isExecutable(path)) {
                    return path.toString();
                }
            } catch (Exception e) {
                // ignore
            }
        }
        return null;
    }

    private static Path resolvePath(String targetPath, String currentDirectory) {
        Path path = Paths.get(targetPath);
        if (!path.isAbsolute()) {
            path = Paths.get(currentDirectory).resolve(path);
        }
        return path.normalize();
    }

    private static List<String> parseArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder currentArg = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean hasToken = false;
        
        int i = 0;
        while (i < input.length()) {
            char c = input.charAt(i);
            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                    hasToken = true;
                } else {
                    currentArg.append(c);
                }
            } else if (inDoubleQuotes) {
                if (c == '"') {
                    inDoubleQuotes = false;
                    hasToken = true;
                } else if (c == '\\') {
                    if (i + 1 < input.length() && isEscapableInDoubleQuotes(input.charAt(i + 1))) {
                        currentArg.append(input.charAt(i + 1));
                        i++;
                    } else {
                        currentArg.append(c);
                    }
                } else {
                    currentArg.append(c);
                }
            } else {
                if (c == '\'') {
                    inSingleQuotes = true;
                    hasToken = true;
                } else if (c == '"') {
                    inDoubleQuotes = true;
                    hasToken = true;
                } else if (c == '\\') {
                    if (i + 1 < input.length()) {
                        currentArg.append(input.charAt(i + 1));
                        i++;
                    } else {
                        currentArg.append(c);
                    }
                    hasToken = true;
                } else if (Character.isWhitespace(c)) {
                    if (hasToken) {
                        args.add(currentArg.toString());
                        currentArg.setLength(0);
                        hasToken = false;
                    }
                } else {
                    currentArg.append(c);
                    hasToken = true;
                }
            }
            i++;
        }
        if (hasToken) {
            args.add(currentArg.toString());
        }
        return args;
    }

    private static boolean isEscapableInDoubleQuotes(char c) {
        return c == '$' || c == '`' || c == '"' || c == '\\' || c == '\n';
    }
}
