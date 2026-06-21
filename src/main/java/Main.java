import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static Path currentDir = Path.of("").toAbsolutePath();
    private static List<BackgroundJob> backgroundJobs = new ArrayList<>();

    private static class BackgroundJob {
        int id;
        Process singleProcess;
        String commandString;

        BackgroundJob(int id, Process process, String commandString) {
            this.id = id;
            this.singleProcess = process;
            this.commandString = commandString;
        }

        boolean isAlive() {
            return singleProcess != null && singleProcess.isAlive();
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            reapCompletedJobs(originalOut);

            System.out.print("$ ");
            System.out.flush();

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            List<String> argsList = parseArguments(input);
            if (argsList.isEmpty()) {
                continue;
            }

            // --- REDIRECTION PARSING ---
            String redirectFile = null;
            String redirectErrFile = null;
            int redirectIndex = -1;
            int redirectErrIndex = -1;
            boolean isAppend = false;    
            boolean isErrAppend = false; 

            for (int i = 0; i < argsList.size(); i++) {
                String arg = argsList.get(i);
                if (arg.equals(">>") || arg.equals("1>>")) {
                    redirectIndex = i;
                    isAppend = true;
                    if (i + 1 < argsList.size()) redirectFile = argsList.get(i + 1);
                    break;
                } else if (arg.equals(">") || arg.equals("1>")) {
                    redirectIndex = i;
                    isAppend = false;
                    if (i + 1 < argsList.size()) redirectFile = argsList.get(i + 1);
                    break;
                } else if (arg.equals("2>>")) {
                    redirectErrIndex = i;
                    isErrAppend = true;
                    if (i + 1 < argsList.size()) redirectErrFile = argsList.get(i + 1);
                    break;
                } else if (arg.equals("2>")) {
                    redirectErrIndex = i;
                    isErrAppend = false;
                    if (i + 1 < argsList.size()) redirectErrFile = argsList.get(i + 1);
                    break;
                }
            }

            List<String> commandArgs = argsList;
            if (redirectIndex != -1) {
                commandArgs = new ArrayList<>(argsList.subList(0, redirectIndex));
            } else if (redirectErrIndex != -1) {
                commandArgs = new ArrayList<>(argsList.subList(0, redirectErrIndex));
            }

            if (commandArgs.isEmpty()) continue;

            // --- BACKGROUND JOB CHECK ---
            boolean isBackground = false;
            if (commandArgs.get(commandArgs.size() - 1).equals("&")) {
                isBackground = true;
                commandArgs = new ArrayList<>(commandArgs.subList(0, commandArgs.size() - 1));
            }

            if (commandArgs.isEmpty()) continue;

            // --- PIPELINE HANDLER (SEQUENTIAL DATASTREAM TRANSFER) ---
            if (commandArgs.contains("|")) {
                List<List<String>> stages = new ArrayList<>();
                List<String> currentStage = new ArrayList<>();
                for (String arg : commandArgs) {
                    if (arg.equals("|")) {
                        stages.add(currentStage);
                        currentStage = new ArrayList<>();
                    } else {
                        currentStage.add(arg);
                    }
                }
                stages.add(currentStage);

                byte[] currentPipelineInput = new byte[0]; // Start with empty input for first stage

                for (int i = 0; i < stages.size(); i++) {
                    List<String> stageArgs = stages.get(i);
                    boolean isLast = (i == stages.size() - 1);
                    String cmd = stageArgs.get(0);

                    ByteArrayOutputStream stageOutputBuffer = new ByteArrayOutputStream();

                    if (isBuiltin(cmd)) {
                        // Execute built-in using our internal routing streams
                        executeBuiltin(stageArgs, new ByteArrayInputStream(currentPipelineInput), stageOutputBuffer, originalErr);
                    } else {
                        // Execute external program via explicit stream piping
                        String executablePath = findInPath(cmd);
                        if (executablePath != null) {
                            ProcessBuilder pb = new ProcessBuilder(stageArgs);
                            pb.directory(currentDir.toFile());
                            
                            // Let standard error leak directly to terminal
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                            Process p = pb.start();

                            // Feed previous pipeline input into the process stdin
                            if (currentPipelineInput.length > 0) {
                                try (OutputStream os = p.getOutputStream()) {
                                    os.write(currentPipelineInput);
                                    os.flush();
                                }
                            } else {
                                p.getOutputStream().close();
                            }

                            // Capture process stdout completely into our buffer
                            try (InputStream is = p.getInputStream()) {
                                is.transferTo(stageOutputBuffer);
                            }
                            p.waitFor();
                        } else {
                            originalErr.println(cmd + ": command not found");
                        }
                    }

                    // Forward captured buffer downstream
                    currentPipelineInput = stageOutputBuffer.toByteArray();

                    // If it's the last stage, push to real terminal stdout or redirection file targets
                    if (isLast) {
                        if (redirectFile != null) {
                            Path targetFile = currentDir.resolve(redirectFile).normalize();
                            if (targetFile.getParent() != null) {
                                Files.createDirectories(targetFile.getParent());
                            }
                            try (FileOutputStream fos = new FileOutputStream(targetFile.toFile(), isAppend)) {
                                fos.write(currentPipelineInput);
                            }
                        } else {
                            originalOut.write(currentPipelineInput);
                            originalOut.flush();
                        }
                    }
                }
                continue;
            }

            // --- SINGLE COMMAND FLOW ---
            String command = commandArgs.get(0);
            PrintStream outTarget = originalOut;
            PrintStream errTarget = originalErr;
            FileOutputStream fosOut = null;
            FileOutputStream fosErr = null;

            if (redirectIndex != -1 && redirectFile != null) {
                Path targetFile = currentDir.resolve(redirectFile).normalize();
                if (targetFile.getParent() != null) Files.createDirectories(targetFile.getParent());
                fosOut = new FileOutputStream(targetFile.toFile(), isAppend);
                outTarget = new PrintStream(fosOut);
            }

            if (redirectErrIndex != -1 && redirectErrFile != null) {
                Path targetFile = currentDir.resolve(redirectErrFile).normalize();
                if (targetFile.getParent() != null) Files.createDirectories(targetFile.getParent());
                fosErr = new FileOutputStream(targetFile.toFile(), isErrAppend);
                errTarget = new PrintStream(fosErr);
            }

            if (isBuiltin(command)) {
                if (command.equals("exit")) {
                    if (fosOut != null) fosOut.close();
                    if (fosErr != null) fosErr.close();
                    break;
                }
                executeBuiltin(commandArgs, System.in, outTarget, errTarget);
            } else {
                String executablePath = findInPath(command);
                if (executablePath != null) {
                    ProcessBuilder pb = new ProcessBuilder(commandArgs);
                    pb.directory(currentDir.toFile());
                    
                    if (redirectIndex != -1 && redirectFile != null) {
                        Path targetFile = currentDir.resolve(redirectFile).normalize();
                        pb.redirectOutput(isAppend ? ProcessBuilder.Redirect.appendTo(targetFile.toFile()) : ProcessBuilder.Redirect.to(targetFile.toFile()));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (redirectErrIndex != -1 && redirectErrFile != null) {
                        Path targetFile = currentDir.resolve(redirectErrFile).normalize();
                        pb.redirectError(isErrAppend ? ProcessBuilder.Redirect.appendTo(targetFile.toFile()) : ProcessBuilder.Redirect.to(targetFile.toFile()));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    Process process = pb.start();
                    if (isBackground) {
                        int assignedJobId = getRecycledJobId();
                        System.out.println("[" + assignedJobId + "] " + process.pid());
                        backgroundJobs.add(new BackgroundJob(assignedJobId, process, String.join(" ", commandArgs)));
                    } else {
                        process.waitFor();
                    }
                } else {
                    errTarget.println(command + ": command not found");
                }
            }

            if (fosOut != null) { outTarget.flush(); fosOut.close(); }
            if (fosErr != null) { errTarget.flush(); fosErr.close(); }
        }
    }

    private static boolean isBuiltin(String command) {
        return command.equals("echo") || command.equals("exit") || command.equals("type") || command.equals("pwd") || command.equals("cd") || command.equals("jobs");
    }

    private static void executeBuiltin(List<String> commandArgs, InputStream in, OutputStream out, PrintStream err) throws Exception {
        String command = commandArgs.get(0);
        PrintStream writer = new PrintStream(out);

        if (command.equals("echo")) {
            List<String> echoArgs = commandArgs.subList(1, commandArgs.size());
            writer.println(String.join(" ", echoArgs));
        } else if (command.equals("pwd")) {
            writer.println(currentDir.toString());
        } else if (command.equals("cd")) {
            if (commandArgs.size() < 2) return;
            String targetPathStr = commandArgs.get(1);
            Path targetPath = targetPathStr.equals("~") ? Path.of(System.getenv("HOME") != null ? System.getenv("HOME") : System.getenv("USERPROFILE")) : targetPathStr.startsWith("/") ? Path.of(targetPathStr) : currentDir.resolve(targetPathStr).normalize();
            if (Files.exists(targetPath) && Files.isDirectory(targetPath)) {
                currentDir = targetPath.toAbsolutePath().normalize();
            } else {
                err.println("cd: " + targetPathStr + ": No such file or directory");
            }
        } else if (command.equals("type")) {
            if (commandArgs.size() < 2) return;
            String arg = commandArgs.get(1);
            if (isBuiltin(arg)) {
                writer.println(arg + " is a shell builtin");
            } else {
                String executablePath = findInPath(arg);
                writer.println(executablePath != null ? arg + " is " + executablePath : arg + ": not found");
            }
        } else if (command.equals("jobs")) {
            int maxId = -1, secondMaxId = -1;
            for (BackgroundJob job : backgroundJobs) {
                if (job.id > maxId) { secondMaxId = maxId; maxId = job.id; }
                else if (job.id > secondMaxId) { secondMaxId = job.id; }
            }
            for (BackgroundJob job : backgroundJobs) {
                String marker = job.id == maxId ? "+" : job.id == secondMaxId ? "-" : " ";
                if (job.isAlive()) {
                    writer.println("[" + job.id + "]" + marker + "  " + String.format("%-24s", "Running") + job.commandString + " &");
                } else {
                    writer.println("[" + job.id + "]" + marker + "  " + String.format("%-24s", "Done") + job.commandString);
                }
            }
            backgroundJobs.removeIf(job -> !job.isAlive());
        }
        writer.flush();
    }

    private static int getRecycledJobId() {
        if (backgroundJobs.isEmpty()) return 1;
        int maxId = 0;
        for (BackgroundJob job : backgroundJobs) {
            if (job.id > maxId) maxId = job.id;
        }
        return maxId + 1;
    }

    private static void reapCompletedJobs(PrintStream outTarget) {
        int maxId = -1, secondMaxId = -1;
        for (BackgroundJob job : backgroundJobs) {
            if (job.id > maxId) { secondMaxId = maxId; maxId = job.id; }
            else if (job.id > secondMaxId) { secondMaxId = job.id; }
        }
        Iterator<BackgroundJob> iterator = backgroundJobs.iterator();
        while (iterator.hasNext()) {
            BackgroundJob job = iterator.next();
            if (!job.isAlive()) {
                String marker = job.id == maxId ? "+" : job.id == secondMaxId ? "-" : " ";
                outTarget.println("[" + job.id + "]" + marker + "  " + String.format("%-24s", "Done") + job.commandString);
                iterator.remove();
            }
        }
    }

    private static List<String> parseArguments(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder currentArg = new StringBuilder();
        boolean inSingleQuotes = false, inDoubleQuotes = false, hasContent = false; 

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < input.length()) { i++; currentArg.append(input.charAt(i)); hasContent = true; }
            } else if (c == '\\' && inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    char nextChar = input.charAt(i + 1);
                    if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') { currentArg.append(nextChar); i++; } 
                    else { currentArg.append(c); }
                    hasContent = true;
                } else { currentArg.append(c); hasContent = true; }
            } else if (c == '\'' && !inDoubleQuotes) { inSingleQuotes = !inSingleQuotes; hasContent = true; } 
            else if (c == '"' && !inSingleQuotes) { inDoubleQuotes = !inDoubleQuotes; hasContent = true; } 
            else if (c == ' ' && !inSingleQuotes && !inDoubleQuotes) {
                if (currentArg.length() > 0 || hasContent) { result.add(currentArg.toString()); currentArg.setLength(0); hasContent = false; }
            } else { currentArg.append(c); }
        }
        if (currentArg.length() > 0 || hasContent) result.add(currentArg.toString());
        return result;
    }

    private static String findInPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String dir : pathEnv.split(File.pathSeparator)) {
                Path fullPath = Path.of(dir, command);
                if (Files.exists(fullPath) && Files.isExecutable(fullPath)) return fullPath.toString();
            }
        }
        return null;
    }
}