package org.plaid;

import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class GitWrap {
    private static final String GIT_BIN = "/usr/bin/git";

    private static final Set<String> SUPPORTED_COMMANDS =
            Set.of("status", "clean");

    private static final long COMMAND_TIMEOUT_SECONDS = 10;

    public static void main(String[] args) throws Exception {

        if (args.length == 0) {
            printError("Usage: gitwrap <status|clean> [--dry-run] [--yes]");
            return;
        }

        String command = args[0];

        boolean dryRun = Arrays.asList(args).contains("--dry-run");
        boolean yes = Arrays.asList(args).contains("--yes");

        if (!validateBeforeExecution(command)) {
            return;
        }

        if (command.equals("status")) {
            handleStatus(dryRun);
        } else if (command.equals("clean")) {
            handleClean(dryRun, yes);
        }
    }

    private static boolean validateBeforeExecution(String command) {

        if (!validateSupportedCommand(command)) return false;

        if (!validateGitBinary()) return false;

        if (!validateInsideGitRepo()) return false;

        return true;
    }

    private static boolean validateSupportedCommand(String command) {
        if (!SUPPORTED_COMMANDS.contains(command)) {
            printError("Unsupported command: " + command);
            return false;
        }
        return true;
    }

    private static boolean validateGitBinary() {
        File git = new File(GIT_BIN);

        if (!git.exists()) {
            printError("Git binary not found: " + GIT_BIN);
            return false;
        }

        if (!git.canExecute()) {
            printError("Git binary is not executable: " + GIT_BIN);
            return false;
        }

        return true;
    }

    private static boolean validateInsideGitRepo() {
        try {
            List<String> output = runGit("rev-parse", "--is-inside-work-tree");

            if (output.isEmpty() || !output.get(0).equals("true")) {
                printError("Not inside a git repository");
                return false;
            }

            return true;

        } catch (Exception e) {
            printError("Not inside a git repository");
            return false;
        }
    }

    private static void handleStatus(boolean dryRun) throws Exception {

        List<String> lines = runGit("status", "--porcelain=v1", "-b");

        String branch = "";
        List<String> staged = new ArrayList<>();
        List<String> unstaged = new ArrayList<>();
        List<String> untracked = new ArrayList<>();

        for (String line : lines) {

            if (line.startsWith("## ")) {
                branch = parseBranch(line);
            } else if (line.startsWith("?? ")) {
                untracked.add(line.substring(3));
            } else if (line.length() >= 4) {

                char stagedStatus = line.charAt(0);
                char unstagedStatus = line.charAt(1);
                String file = line.substring(3);

                if (stagedStatus != ' ') staged.add(file);
                if (unstagedStatus != ' ') unstaged.add(file);
            }
        }

        System.out.println("action: status");

        if (dryRun) {
            System.out.println("dry_run: true");
        }

        System.out.println("branch: " + branch);

        printList("staged_files", staged);
        printList("unstaged_files", unstaged);
        printList("untracked_files", untracked);
    }

    private static void handleClean(boolean dryRun, boolean yes) throws Exception {

        List<String> preview = runGit("clean", "-fdn");

        List<String> files = preview.stream()
                .filter(line -> line.startsWith("Would remove "))
                .map(line -> line.substring("Would remove ".length()))
                .collect(Collectors.toList());

        if (dryRun) {
            System.out.println("dry_run: true");
            System.out.println("action: clean");
            printList("files", files);
            return;
        }

        if (files.isEmpty()) {
            System.out.println("action: clean");
            System.out.println("deleted_files: []");
            return;
        }

        if (!yes) {
            System.out.print("This will delete " + files.size() + " untracked files. Continue? [y/N]: ");

            Scanner scanner = new Scanner(System.in);
            String input = scanner.nextLine().trim().toLowerCase();

            if (!input.equals("y") && !input.equals("yes")) {
                System.out.println("action: clean");
                System.out.println("cancelled: true");
                printList("files", files);
                return;
            }
        }

        runGit("clean", "-fd");

        System.out.println("action: clean");
        printList("deleted_files", files);
    }

    private static void deleteSingleFile(String file) throws Exception {
        runGit("clean", "-f", "--", file);
    }

    private static String parseBranch(String line) {

        String branch = line.substring(3).trim();

        if (branch.startsWith("No commits yet on ")) {
            return branch.replace("No commits yet on ", "").trim();
        }

        if (branch.startsWith("HEAD")) {
            return "DETACHED";
        }

        if (branch.contains("...")) {
            branch = branch.substring(0, branch.indexOf("..."));
        }

        if (branch.contains("[")) {
            branch = branch.substring(0, branch.indexOf("["));
        }

        return branch.trim();
    }

    private static List<String> runGit(String... args) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add(GIT_BIN);
        cmd.addAll(Arrays.asList(args));
        return runCommand(cmd);
    }

    private static List<String> runCommand(List<String> cmd) throws Exception {

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);

        Process process = pb.start();

        List<String> lines = new ArrayList<>();

        try (BufferedReader reader =
                     new BufferedReader(new InputStreamReader(process.getInputStream()))) {

            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }

        boolean finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS);

        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Command timed out");
        }

        if (process.exitValue() != 0) {
            throw new RuntimeException("Command failed: " + String.join(" ", cmd));
        }

        return lines;
    }

    private static void printList(String name, List<String> values) {
        if (values == null || values.isEmpty()) return;

        System.out.println(name + ":");
        for (String value : values) {
            System.out.println("  - " + value);
        }
    }

    private static void printError(String message) {
        System.out.println("error: true");
        System.out.println("message: \"" + message + "\"");
    }
}