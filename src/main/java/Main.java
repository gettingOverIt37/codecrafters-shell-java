import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static Path currentDir = Path.of("").toAbsolutePath();
    
    private static class BackgroundJob {
        int id;
        Process process;
        String commandString;

        BackgroundJob(int id, Process process, String commandString) {
            this.id = id;
            this.process = process;
            this.commandString = commandString;
        }
    }
    
    private static List<BackgroundJob> backgroundJobs = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            // Automatic Reaping before the next prompt is displayed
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
                    if (i + 1 < argsList.size()) {
                        redirectFile = argsList.get(i + 1);
                    }
                    break;
                } else if (arg.equals(">") || arg.equals("1>")) {
                    redirectIndex = i;
                    isAppend = false;
                    if (i + 1 < argsList.size()) {
                        redirectFile = argsList.get(i + 1);
                    }
                    break;
                } else if (arg.equals("2>>")) {
                    redirectErrIndex = i;
                    isErrAppend = true;
                    if (i + 1 < argsList.size()) {
                        redirectErrFile = argsList.get(i + 1);
                    }
                    break;
                } else if (arg.equals("2>")) {
                    redirectErrIndex = i;
                    isErrAppend = false;
                    if (i + 1 < argsList.size()) {
                        redirectErrFile = argsList.get(i + 1);
                    }
                    break;
                }
            }

            List<String> commandArgs = argsList;
            if (redirectIndex != -1) {
                commandArgs = new ArrayList<>(argsList.subList(0, redirectIndex));
            } else if (redirectErrIndex != -1) {
                commandArgs = new ArrayList<>(argsList.subList(0, redirectErrIndex));
            }

            if (commandArgs.isEmpty()) {
                continue;
            }

            // --- BACKGROUND JOB CHECK ---
            boolean isBackground = false;
            if (commandArgs.get(commandArgs.size() - 1).equals("&")) {
                isBackground = true;
                commandArgs = new ArrayList<>(commandArgs.subList(0, commandArgs.size() - 1));
            }

            if (commandArgs.isEmpty()) {
                continue;
            }

            // --- PIPELINE DETECTOR LOGIC ---
            int pipeIndex = commandArgs.indexOf("|");
            if (pipeIndex != -1) {
                List<String> leftCmdArgs = new ArrayList<>(commandArgs.subList(0, pipeIndex));
                List<String> rightCmdArgs = new ArrayList<>(commandArgs.subList(pipeIndex + 1, commandArgs.size()));

                if (!leftCmdArgs.isEmpty() && !rightCmdArgs.isEmpty()) {
                    String leftCmd = leftCmdArgs.get(0);
                    String rightCmd = rightCmdArgs.get(0);

                    if (findInPath(leftCmd) != null && findInPath(rightCmd) != null) {
                        ProcessBuilder pbLeft = new ProcessBuilder(leftCmdArgs);
                        pbLeft.directory(currentDir.toFile());

                        ProcessBuilder pbRight = new ProcessBuilder(rightCmdArgs);
                        pbRight.directory(currentDir.toFile());

                        // Set up standard environment targets
                        pbLeft.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        pbLeft.redirectError(ProcessBuilder.Redirect.INHERIT);
                        pbRight.redirectError(ProcessBuilder.Redirect.INHERIT);
                        pbRight.redirectOutput(ProcessBuilder.Redirect.INHERIT);

                        // Fire concurrent execution stream sequence via Java Pipeline API
                        List<Process> pipeline = ProcessBuilder.startPipeline(List.of(pbLeft, pbRight));
                        
                        if (isBackground) {
                            int assignedJobId = getRecycledJobId();
                            Process lastProcess = pipeline.get(pipeline.size() - 1);
                            System.out.println("[" + assignedJobId + "] " + lastProcess.pid());
                            backgroundJobs.add(new BackgroundJob(assignedJobId, lastProcess, String.join(" ", commandArgs)));
                        } else {
                            for (Process p : pipeline) {
                                p.waitFor();
                            }
                        }
                        continue;
                    }
                }
            }

            String command = commandArgs.get(0);
            PrintStream outTarget = originalOut;
            PrintStream errTarget = originalErr;
            FileOutputStream fosOut = null;
            FileOutputStream fosErr = null;

            if (redirectIndex != -1 && redirectFile != null) {
                Path targetFile = currentDir.resolve(redirectFile).normalize();
                if (targetFile.getParent() != null) {
                    Files.createDirectories(targetFile.getParent());
                }
                fosOut = new FileOutputStream(targetFile.toFile(), isAppend);
                outTarget = new PrintStream(fosOut);
            }

            if (redirectErrIndex != -1 && redirectErrFile != null) {
                Path targetFile = currentDir.resolve(redirectErrFile).normalize();
                if (targetFile.getParent() != null) {
                    Files.createDirectories(targetFile.getParent());
                }
                fosErr = new FileOutputStream(targetFile.toFile(), isErrAppend);
                errTarget = new PrintStream(fosErr);
            }

            // 1. Handle 'exit' builtin
            if (command.equals("exit")) {
                if (fosOut != null) fosOut.close();
                if (fosErr != null) fosErr.close();
                break;
            }

            // 2. Handle 'echo' builtin
            else if (command.equals("echo")) {
                List<String> echoArgs = commandArgs.subList(1, commandArgs.size());
                outTarget.println(String.join(" ", echoArgs));
            }

            // 3. Handle 'pwd' builtin
            else if (command.equals("pwd")) {
                outTarget.println(currentDir.toString());
            }

            // 4. Handle 'jobs' builtin
            else if (command.equals("jobs")) {
                int maxId = -1;
                int secondMaxId = -1;

                for (BackgroundJob job : backgroundJobs) {
                    if (job.id > maxId) {
                        secondMaxId = maxId;
                        maxId = job.id;
                    } else if (job.id > secondMaxId) {
                        secondMaxId = job.id;
                    }
                }

                Iterator<BackgroundJob> iterator = backgroundJobs.iterator();
                while (iterator.hasNext()) {
                    BackgroundJob job = iterator.next();
                    
                    String marker = " ";
                    if (job.id == maxId) {
                        marker = "+";
                    } else if (job.id == secondMaxId) {
                        marker = "-";
                    }

                    if (job.process.isAlive()) {
                        String statusField = String.format("%-24s", "Running");
                        outTarget.println("[" + job.id + "]" + marker + "  " + statusField + job.commandString + " &");
                    } else {
                        String statusField = String.format("%-24s", "Done");
                        outTarget.println("[" + job.id + "]" + marker + "  " + statusField + job.commandString);
                        iterator.remove();
                    }
                }
            }

            // 5. Handle 'cd' builtin
            else if (command.equals("cd")) {
                if (commandArgs.size() < 2) {
                    if (fosOut != null) fosOut.close();
                    if (fosErr != null) fosErr.close();
                    continue;
                }
                String targetPathStr = commandArgs.get(1);
                Path targetPath;

                if (targetPathStr.equals("~")) {
                    String homeEnv = System.getenv("HOME");
                    if (homeEnv == null) {
                        homeEnv = System.getenv("USERPROFILE");
                    }
                    targetPath = Path.of(homeEnv);
                } else if (targetPathStr.startsWith("/")) {
                    targetPath = Path.of(targetPathStr);
                } else {
                    targetPath = currentDir.resolve(targetPathStr).normalize();
                }

                if (Files.exists(targetPath) && Files.isDirectory(targetPath)) {
                    currentDir = targetPath.toAbsolutePath().normalize();
                } else {
                    errTarget.println("cd: " + targetPathStr + ": No such file or directory");
                }
            }

            // 6. Handle 'type' builtin
            else if (command.equals("type")) {
                if (commandArgs.size() < 2) {
                    if (fosOut != null) fosOut.close();
                    if (fosErr != null) fosErr.close();
                    continue;
                }
                String arg = commandArgs.get(1);
                
                if (arg.equals("echo") || arg.equals("exit") || arg.equals("type") || arg.equals("pwd") || arg.equals("cd") || arg.equals("jobs")) {
                    outTarget.println(arg + " is a shell builtin");
                } else {
                    String executablePath = findInPath(arg);
                    if (executablePath != null) {
                        outTarget.println(arg + " is " + executablePath);
                    } else {
                        outTarget.println(arg + ": not found");
                    }
                }
            }

            // 7. Handle single external program execution
            else {
                String executablePath = findInPath(command);
                if (executablePath != null) {
                    ProcessBuilder pb = new ProcessBuilder(commandArgs);
                    pb.directory(currentDir.toFile());
                    
                    if (redirectIndex != -1 && redirectFile != null) {
                        Path targetFile = currentDir.resolve(redirectFile).normalize();
                        if (isAppend) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(targetFile.toFile()));
                        } else {
                            pb.redirectOutput(targetFile.toFile());
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (redirectErrIndex != -1 && redirectErrFile != null) {
                        Path targetFile = currentDir.resolve(redirectErrFile).normalize();
                        if (isErrAppend) {
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(targetFile.toFile()));
                        } else {
                            pb.redirectError(targetFile.toFile());
                        }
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

            if (fosOut != null) {
                outTarget.flush();
                fosOut.close();
            }
            if (fosErr != null) {
                errTarget.flush();
                fosErr.close();
            }
        }
    }

    private static int getRecycledJobId() {
        if (backgroundJobs.isEmpty()) {
            return 1;
        }
        int maxId = 0;
        for (BackgroundJob job : backgroundJobs) {
            if (job.id > maxId) {
                maxId = job.id;
            }
        }
        return maxId + 1;
    }

    private static void reapCompletedJobs(PrintStream outTarget) {
        int maxId = -1;
        int secondMaxId = -1;

        for (BackgroundJob job : backgroundJobs) {
            if (job.id > maxId) {
                secondMaxId = maxId;
                maxId = job.id;
            } else if (job.id > secondMaxId) {
                secondMaxId = job.id;
            }
        }

        Iterator<BackgroundJob> iterator = backgroundJobs.iterator();
        while (iterator.hasNext()) {
            BackgroundJob job = iterator.next();
            if (!job.process.isAlive()) {
                String marker = " ";
                if (job.id == maxId) {
                    marker = "+";
                } else if (job.id == secondMaxId) {
                    marker = "-";
                }

                String statusField = String.format("%-24s", "Done");
                outTarget.println("[" + job.id + "]" + marker + "  " + statusField + job.commandString);
                iterator.remove();
            }
        }
    }

    private static List<String> parseArguments(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder currentArg = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean hasContent = false; 

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    i++; 
                    currentArg.append(input.charAt(i));
                    hasContent = true;
                }
            } 
            else if (c == '\\' && inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    char nextChar = input.charAt(i + 1);
                    if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                        currentArg.append(nextChar);
                        i++; 
                    } else {
                        currentArg.append(c); 
                    }
                    hasContent = true;
                } else {
                    currentArg.append(c);
                    hasContent = true;
                }
            } 
            else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                hasContent = true;
            } 
            else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                hasContent = true;
            } 
            else if (c == ' ' && !inSingleQuotes && !inDoubleQuotes) {
                if (currentArg.length() > 0 || hasContent) {
                    result.add(currentArg.toString());
                    currentArg.setLength(0);
                    hasContent = false;
                }
            } 
            else {
                currentArg.append(c);
            }
        }

        if (currentArg.length() > 0 || hasContent) {
            result.add(currentArg.toString());
        }

        return result;
    }

    private static String findInPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] directories = pathEnv.split(File.pathSeparator);
            for (String dir : directories) {
                Path fullPath = Path.of(dir, command);
                if (Files.exists(fullPath) && Files.isExecutable(fullPath)) {
                    return fullPath.toString();
                }
            }
        }
        return null;
    }
}