package io.github.wurtzitane.avogadro.cas;

/** Standalone console using the same Java authoring service as Minecraft commands. */
public final class CasCli {
    private CasCli() {}

    /** Opens the interactive console without arguments, or executes one command supplied by an external caller. */
    public static void main(String[] args) throws java.io.IOException {
        if (args.length > 0) {
            if (!run(args))
                System.exit(1);
            return;
        }
        System.out.println(
                "Avogadro CAS console. Type help for commands; exit to close. Keys are entered only through configure.");
        var reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8));
        var worker = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Avogadro CAS console");
            t.setDaemon(true);
            return t;
        });
        java.util.concurrent.Future<?> job = null;
        try {
            for (;;) {
                System.out.print("cas> ");
                String line = reader.readLine();
                if (line == null || line.strip().equals("exit") || line.strip().equals("quit"))
                    return;
                if (line.isBlank())
                    continue;
                try {
                    String[] command = CasSyntax.parse(line);
                    int offset = command.length > 0 && command[0].equals("cas") ? 1 : 0;
                    String action = command.length > offset ? command[offset] : "help";
                    if (action.equals("status")) {
                        System.out.println(job != null && !job.isDone() ? "CAS operation running" : "CAS idle");
                        continue;
                    }
                    if (action.equals("cancel")) {
                        if (job != null)
                            job.cancel(true);
                        System.out.println("Cancellation requested.");
                        continue;
                    }
                    if (action.equals("help")) {
                        run(command);
                        continue;
                    }
                    if (job != null && !job.isDone()) {
                        System.out.println("A CAS operation is running; cancel it first.");
                        continue;
                    }
                    if (action.equals("configure")) {
                        run(command);
                        continue;
                    }
                    job = worker.submit(() -> run(command));
                } catch (CasService.Problem error) {
                    System.err.println(error.getMessage());
                }
            }
        } finally {
            if (job != null)
                job.cancel(true);
            worker.shutdownNow();
        }
    }

    /** Returns failure without printing remote exceptions, response bodies, or credentials. */
    private static boolean run(String[] args) {
        try {
            if ((args.length == 1 && args[0].equals("configure"))
                    || (args.length == 2 && args[0].equals("cas") && args[1].equals("configure"))) {
                var console = System.console();
                if (console == null)
                    throw new CasService.Problem(
                            "Use an interactive terminal for masked key entry, or set CAS_API_KEY.");
                char[] key = console.readPassword("CAS API key (hidden): ");
                if (key == null)
                    return true;
                CasService.saveKey(java.nio.file.Path.of("config/avogadro/cas-api-key"), key);
                System.out.println("Key saved locally.");
                return true;
            }
            new CasService(java.nio.file.Path.of("."), null).execute(args, System.out::println);
            return true;
        } catch (CasService.Problem error) {
            System.err.println(error.getMessage());
            return false;
        } catch (Exception error) {
            System.err.println(
                    "CAS operation failed. Check credentials, input and destination. Existing files were preserved.");
            return false;
        }
    }
}
