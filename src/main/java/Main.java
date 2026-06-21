import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.concurrent.TimeUnit;


public class Main {
    private static void reapJobs() throws InterruptedException {

        List<Job> currentJobs = new ArrayList<>(jobs);
        List<Job> finishedJobs = new ArrayList<>();

        // Update status of every job
        for (Job job : currentJobs) {

            if (job.process.waitFor(0, TimeUnit.SECONDS)) {
                job.status = "Done";
                finishedJobs.add(job);
            } else {
                job.status = "Running";
            }
        }

        // Print all jobs in job-number order
        for (int i = 0; i < currentJobs.size(); i++) {

            Job job = currentJobs.get(i);

            char marker = ' ';

            if (i == currentJobs.size() - 1)
                marker = '+';
            else if (i == currentJobs.size() - 2)
                marker = '-';

            if (job.status.equals("Done")) {

                System.out.printf(
                        "[%d]%c  %-24s%s%n",
                        job.jobId,
                        marker,
                        "Done",
                        job.command.replaceFirst("\\s*&\\s*$", ""));
            }
        }

        jobs.removeAll(finishedJobs);
    }

    static class Job {

        int jobId;
        Process process;
        String command;
        String status;

        Job(int jobId, Process process, String command) {
            this.jobId = jobId;
            this.process = process;
            this.command = command;
            this.status = "Running";
        }
    }

    static class BuiltinExecutionResult {
        boolean handled;
        String currentDirectory;

        BuiltinExecutionResult(boolean handled, String currentDirectory) {
            this.handled = handled;
            this.currentDirectory = currentDirectory;
        }
    }

    private static List<Job> jobs = new ArrayList<>();

    public static List<String> parseCommand(String command) {

        List<String> result = new ArrayList<>();

        StringBuilder current = new StringBuilder();

        boolean insideQuote = false;
        boolean insideDoubleQuote = false;
        boolean escaping = false;

        for (int i = 0; i < command.length(); i++) {

            char ch = command.charAt(i);
            if (escaping) {
                current.append(ch);
                escaping = false;
                continue;
            }
            if (insideDoubleQuote && ch == '\\') {

                if (i + 1 < command.length()) {

                    char next = command.charAt(i + 1);

                    if (next == '"' || next == '\\') {

                        escaping = true;
                        continue;
                    }
                }

                current.append('\\');
                continue;
            }
            if (ch == '\\' && !insideQuote && !insideDoubleQuote) {
                escaping = true;
                continue;
            }

            if (ch == '\'' && !insideDoubleQuote) {
                insideQuote = !insideQuote;
                continue;
            }
            if (ch == '"' && !insideQuote) {
                insideDoubleQuote = !insideDoubleQuote;
                continue;
            }

            else if (Character.isWhitespace(ch) && !insideQuote && !insideDoubleQuote) {

                if (current.length() > 0) {
                    result.add(current.toString());
                    current.setLength(0);
                }

            }

            else {
                current.append(ch);
            }
        }

        if (current.length() > 0) {
            result.add(current.toString());
        }

        return result;
    }

    public static List<String> splitPipeline(String command) {
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean insideQuote = false;
        boolean insideDoubleQuote = false;
        boolean escaping = false;

        for (int i = 0; i < command.length(); i++) {
            char ch = command.charAt(i);

            if (escaping) {
                current.append(ch);
                escaping = false;
                continue;
            }

            if (insideDoubleQuote && ch == '\\') {
                if (i + 1 < command.length()) {
                    char next = command.charAt(i + 1);
                    if (next == '"' || next == '\\') {
                        escaping = true;
                        continue;
                    }
                }
                current.append(ch);
                continue;
            }

            if (ch == '\\' && !insideQuote && !insideDoubleQuote) {
                escaping = true;
                continue;
            }

            if (ch == '\'' && !insideDoubleQuote) {
                insideQuote = !insideQuote;
                current.append(ch);
                continue;
            }

            if (ch == '"' && !insideQuote) {
                insideDoubleQuote = !insideDoubleQuote;
                current.append(ch);
                continue;
            }

            if (ch == '|' && !insideQuote && !insideDoubleQuote) {
                segments.add(current.toString().trim());
                current.setLength(0);
                continue;
            }

            current.append(ch);
        }

        if (current.length() > 0) {
            segments.add(current.toString().trim());
        }

        return segments;
    }

    private static boolean isBuiltin(String command) {
        return command.equals("exit") || command.equals("echo") || command.equals("type") ||
                command.equals("pwd") || command.equals("cd") || command.equals("jobs");
    }

    private static String resolveCommandPath(String command) {
        boolean hasExplicitPath = command.contains("/");
        if (File.separatorChar != '/' && command.indexOf(File.separatorChar) >= 0) {
            hasExplicitPath = true;
        }

        if (hasExplicitPath) {
            File file = new File(command);
            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getPath();
            }
            return null;
        }

        String pathenv = System.getenv("PATH");
        String[] directories = pathenv.split(java.io.File.pathSeparator);
        String pathext = System.getenv("PATHEXT");
        List<String> extensions = new ArrayList<>();

        extensions.add("");
        if (pathext != null && !pathext.isEmpty()) {
            for (String extension : pathext.split(";")) {
                if (!extension.isEmpty()) {
                    extensions.add(extension.toLowerCase());
                }
            }
        }

        for (String directory : directories) {
            for (String extension : extensions) {
                String candidate = command;
                if (!extension.isEmpty() && !command.toLowerCase().endsWith(extension)) {
                    candidate = command + extension;
                }

                java.io.File file = new java.io.File(directory, candidate);
                if (file.exists() && file.isFile() && file.canExecute()) {
                    return file.getAbsolutePath();
                }
            }
        }

        return null;
    }

    private static boolean commandExists(String command) {
        return resolveCommandPath(command) != null;
    }

    private static boolean useResolvedCommandForExecution() {
        return File.separatorChar == '\\';
    }

    private static void writeLine(OutputStream outputStream, String text) throws IOException {
        outputStream.write((text + System.lineSeparator()).getBytes(StandardCharsets.UTF_8));
        outputStream.flush();
    }

    private static BuiltinExecutionResult executeBuiltin(
            List<String> parts,
            String currentdirectory,
            OutputStream stdout,
            OutputStream stderr) throws Exception {

        if (parts.isEmpty()) {
            return new BuiltinExecutionResult(false, currentdirectory);
        }

        String cmd = parts.get(0);

        if (cmd.equals("exit")) {
            return new BuiltinExecutionResult(true, currentdirectory);
        }

        if (cmd.equals("echo")) {
            String text = String.join(" ", parts.subList(1, parts.size()));
            writeLine(stdout, text);
            return new BuiltinExecutionResult(true, currentdirectory);
        }

        if (cmd.equals("pwd")) {
            writeLine(stdout, currentdirectory);
            return new BuiltinExecutionResult(true, currentdirectory);
        }

        if (cmd.equals("cd")) {
            String path;
            if (parts.size() < 2) {
                path = System.getenv("HOME");
            } else {
                path = parts.get(1);
            }

            File file;
            if (path.equals("~")) {
                path = System.getenv("HOME");
            }

            if (path.startsWith("/")) {
                file = new File(path);
            } else {
                file = new File(currentdirectory, path);
            }

            if (file.exists() && file.isDirectory()) {
                return new BuiltinExecutionResult(true, file.getCanonicalPath());
            }

            writeLine(stdout, "cd: " + path + ": No such file or directory");
            return new BuiltinExecutionResult(true, currentdirectory);
        }

        if (cmd.equals("type")) {
            if (parts.size() < 2) {
                writeLine(stdout, "type: missing argument");
            } else {
                String target = parts.get(1);
                if (isBuiltin(target)) {
                    writeLine(stdout, target + " is a shell builtin");
                } else {
                    String resolvedPath = resolveCommandPath(target);
                    if (resolvedPath != null) {
                        writeLine(stdout, target + " is " + resolvedPath);
                    } else {
                        writeLine(stdout, target + ": not found");
                    }
                }
            }
            return new BuiltinExecutionResult(true, currentdirectory);
        }

        if (cmd.equals("jobs")) {
            PrintStream printStream = new PrintStream(stdout, true, StandardCharsets.UTF_8);
            List<Job> finishedJobs = new ArrayList<>();
            List<Job> currentJobs = new ArrayList<>(jobs);
            for (Job job : currentJobs) {
                if (!job.process.isAlive()) {
                    job.process.waitFor();
                    job.status = "Done";
                    finishedJobs.add(job);
                } else {
                    job.status = "Running";
                }
            }

            for (int i = 0; i < currentJobs.size(); i++) {
                Job job = currentJobs.get(i);

                char marker = ' ';
                if (i == currentJobs.size() - 1) {
                    marker = '+';
                } else if (i == currentJobs.size() - 2) {
                    marker = '-';
                }

                String displayCommand = job.command;
                if (job.status.equals("Done")) {
                    displayCommand = displayCommand.replaceFirst("\\s*&\\s*$", "");
                }

                printStream.printf(
                        "[%d]%c  %-24s%s%n",
                        job.jobId,
                        marker,
                        job.status,
                        displayCommand);
            }

            jobs.removeAll(finishedJobs);
            printStream.flush();
            return new BuiltinExecutionResult(true, currentdirectory);
        }

        return new BuiltinExecutionResult(false, currentdirectory);
    }

    private static void executeExternalCommand(
            List<String> parts,
            String currentdirectory,
            byte[] stdinBytes,
            OutputStream stdout,
            OutputStream stderr) throws Exception {

        String resolvedPath = resolveCommandPath(parts.get(0));
        if (resolvedPath == null) {
            writeLine(stdout, parts.get(0) + ": command not found");
            return;
        }

        List<String> commandParts = new ArrayList<>(parts);
        if (useResolvedCommandForExecution()) {
            commandParts.set(0, resolvedPath);
        }

        ProcessBuilder pb = new ProcessBuilder(commandParts);
        pb.directory(new File(currentdirectory));
        Process process = pb.start();

        Thread stdinThread = null;
        if (stdinBytes != null) {
            stdinThread = new Thread(() -> {
                try {
                    process.getOutputStream().write(stdinBytes);
                    process.getOutputStream().close();
                } catch (IOException e) {
                }
            });
            stdinThread.start();
        } else {
            process.getOutputStream().close();
        }

        Thread stdoutThread = new Thread(() -> {
            try {
                process.getInputStream().transferTo(stdout);
                stdout.flush();
            } catch (IOException e) {
            }
        });
        stdoutThread.start();

        Thread stderrThread = new Thread(() -> {
            try {
                process.getErrorStream().transferTo(stderr);
                stderr.flush();
            } catch (IOException e) {
            }
        });
        stderrThread.start();

        if (stdinThread != null) {
            stdinThread.join();
        }
        stdoutThread.join();
        stderrThread.join();
        process.waitFor();
    }

    private static int getNextJobId() {

        if (jobs.isEmpty()) {
            return 1;
        }
    
        int max = 0;
    
        for (Job job : jobs) {
            if (job.jobId > max) {
                max = job.jobId;
            }
        }
    
        return max + 1;
    }

    public static void main(String[] args) throws Exception {
        Scanner mani = new Scanner(System.in);
        String currentdirectory = System.getProperty("user.dir");

        while (true) {
            
            System.out.print("$ ");
            if (!mani.hasNextLine()) {

                break;
            }
            String command = mani.nextLine();

            List<String> pipelineSegments = splitPipeline(command);

            if (pipelineSegments.size() >= 2) {
                List<List<String>> pipelineCommands = new ArrayList<>();
                boolean hasBuiltinStage = false;

                for (String segment : pipelineSegments) {
                    List<String> stageParts = parseCommand(segment);
                    if (stageParts.isEmpty()) {
                        pipelineCommands.clear();
                        break;
                    }
                    if (isBuiltin(stageParts.get(0))) {
                        hasBuiltinStage = true;
                    }
                    pipelineCommands.add(stageParts);
                }

                if (pipelineCommands.isEmpty()) {
                    continue;
                }

                boolean missingCommand = false;
                for (List<String> stageParts : pipelineCommands) {
                    String stageCommand = stageParts.get(0);
                    if (!isBuiltin(stageCommand) && !commandExists(stageCommand)) {
                        System.out.println(stageCommand + ": command not found");
                        reapJobs();
                        missingCommand = true;
                        break;
                    }
                }

                if (missingCommand) {
                    continue;
                }

                if (!hasBuiltinStage) {
                    List<ProcessBuilder> builders = new ArrayList<>();
                    for (List<String> stageParts : pipelineCommands) {
                        List<String> commandParts = new ArrayList<>(stageParts);
                        if (useResolvedCommandForExecution()) {
                            commandParts.set(0, resolveCommandPath(stageParts.get(0)));
                        }

                        ProcessBuilder builder = new ProcessBuilder(commandParts);
                        builder.directory(new File(currentdirectory));
                        builders.add(builder);
                    }

                    List<Process> processes = ProcessBuilder.startPipeline(builders);
                    Process lastProcess = processes.get(processes.size() - 1);

                    Thread stdoutThread = new Thread(() -> {
                        try {
                            lastProcess.getInputStream().transferTo(System.out);
                        } catch (IOException e) {
                        }
                    });
                    stdoutThread.start();

                    List<Thread> stderrThreads = new ArrayList<>();
                    for (Process process : processes) {
                        Thread stderrThread = new Thread(() -> {
                            try {
                                process.getErrorStream().transferTo(System.err);
                            } catch (IOException e) {
                            }
                        });
                        stderrThread.start();
                        stderrThreads.add(stderrThread);
                    }

                    stdoutThread.join();
                    for (Thread stderrThread : stderrThreads) {
                        stderrThread.join();
                    }
                    for (Process process : processes) {
                        process.waitFor();
                    }
                } else {
                    byte[] pipelineInput = null;

                    for (int index = 0; index < pipelineCommands.size(); index++) {
                        List<String> stageParts = pipelineCommands.get(index);
                        boolean lastStage = index == pipelineCommands.size() - 1;
                        boolean builtinStage = isBuiltin(stageParts.get(0));

                        if (lastStage) {
                            if (builtinStage) {
                                BuiltinExecutionResult result = executeBuiltin(
                                        stageParts,
                                        currentdirectory,
                                        System.out,
                                        System.err);
                                currentdirectory = result.currentDirectory;
                            } else {
                                executeExternalCommand(
                                        stageParts,
                                        currentdirectory,
                                        pipelineInput,
                                        System.out,
                                        System.err);
                            }
                        } else {
                            java.io.ByteArrayOutputStream pipelineBuffer = new java.io.ByteArrayOutputStream();
                            if (builtinStage) {
                                BuiltinExecutionResult result = executeBuiltin(
                                        stageParts,
                                        currentdirectory,
                                        pipelineBuffer,
                                        System.err);
                                currentdirectory = result.currentDirectory;
                            } else {
                                executeExternalCommand(
                                        stageParts,
                                        currentdirectory,
                                        pipelineInput,
                                        pipelineBuffer,
                                        System.err);
                            }
                            pipelineInput = pipelineBuffer.toByteArray();
                        }
                    }
                }

                reapJobs();
                continue;
            }

            if (command.equals("exit") || command.equals("exit 0")) {
                mani.close();
                break;
            }

            List<String> parts = parseCommand(command);

            if (parts.isEmpty()) {
                continue;
            }
            String originalCommand = command;
            boolean background = false;

            if (!parts.isEmpty() && parts.get(parts.size() - 1).equals("&")) {
                background = true;
                parts.remove(parts.size() - 1);
            }

            String outputfile = null;
            String errorfile = null;
            boolean appendoutput = false;
            boolean appenderror = false;
            for (int index = 0; index < parts.size(); index++) {
                String token = parts.get(index);
                if (token.equals(">") || token.equals("1>")) {
                    if (index + 1 < parts.size()) {
                        outputfile = parts.get(index + 1);
                        appendoutput = false;
                        parts = new ArrayList<>(parts.subList(0, index));
                    }
                    break;
                }
                if (token.equals("2>")) {

                    if (index + 1 < parts.size()) {
                        errorfile = parts.get(index + 1);
                        appenderror = false;
                        parts = new ArrayList<>(parts.subList(0, index));
                    }
                    break;
                }
                if (token.equals(">>") || token.equals("1>>")) {
                    if (index + 1 < parts.size()) {
                        outputfile = parts.get(index + 1);
                        appendoutput = true;
                        parts = new ArrayList<>(parts.subList(0, index));
                    }
                    break;
                }
                if (token.equals("2>>")) {

                    if (index + 1 < parts.size()) {
                        errorfile = parts.get(index + 1);
                        appenderror = true;
                        parts = new ArrayList<>(parts.subList(0, index));
                    }
                    break;
                }
            }

            String cmd = parts.get(0);

            BuiltinExecutionResult builtinResult = null;
            if (isBuiltin(cmd)) {
                if (errorfile != null) {
                    new FileOutputStream(errorfile, appenderror).close();
                }

                OutputStream builtinStdout = System.out;
                FileOutputStream builtinFileOutput = null;
                if (outputfile != null) {
                    builtinFileOutput = new FileOutputStream(outputfile, appendoutput);
                    builtinStdout = builtinFileOutput;
                }

                try {
                    builtinResult = executeBuiltin(parts, currentdirectory, builtinStdout, System.err);
                    currentdirectory = builtinResult.currentDirectory;
                } finally {
                    if (builtinFileOutput != null) {
                        builtinFileOutput.close();
                    }
                }
            } else {

                String resolvedPath = resolveCommandPath(cmd);
                if (resolvedPath != null) {
                    if (useResolvedCommandForExecution()) {
                        parts.set(0, resolvedPath);
                    }
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentdirectory));
                    if (background) {
                        pb.inheritIO();
                    }

                    if (outputfile != null) {
                        if (appendoutput) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(outputfile)));
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.to(new File(outputfile)));
                        }
                    }
                    if (errorfile != null) {
                        if (appenderror) {
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(errorfile)));
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.to(new File(errorfile)));
                        }
                    }

                    Process process = pb.start();
                    if (background) {
                        int jobId = getNextJobId();

                        Job job = new Job(jobId, process, originalCommand);
                        jobs.add(job);

                        System.out.println("[" + jobId + "] " + process.pid());

                    }
                    if (!background) {
                        Thread stdoutThread = null;

                        if (outputfile == null) {
                            stdoutThread = new Thread(() -> {
                                try {
                                    process.getInputStream().transferTo(System.out);
                                } catch (java.io.IOException e) {

                                }
                            });
                            stdoutThread.start();
                        }
                        Thread stderrThread = null;

                        if (errorfile == null) {
                            stderrThread = new Thread(() -> {
                                try {
                                    process.getErrorStream().transferTo(System.err);
                                } catch (IOException e) {
                                }
                            });
                            stderrThread.start();
                        }

                        if (stdoutThread != null) {
                            stdoutThread.join();
                        }

                        if (stderrThread != null) {
                            stderrThread.join();
                        }
                        process.waitFor();
                    }
                } else {
                    System.out.println(cmd + ": command not found");
                }
            }
            if (!cmd.equals("jobs")) {
                reapJobs();
            }
        }
    }
}