package n_body_platform_thread;

public final class SimulationMain {
    public static void main(String[] args) throws InterruptedException {
        int numberOfBodies = 5000;
        int steps = 100;
        int numberOfWorkers = Runtime.getRuntime().availableProcessors() + 1;
        NBodySimulation simulation = new NBodySimulation(numberOfWorkers);
        simulation.initRandom(numberOfBodies);

        long startTime = System.currentTimeMillis();    	
        log("Starting platform-thread simulation: " + numberOfBodies
                + " bodies, " + steps + " steps, up to " + numberOfWorkers + " workers");

        simulation.execute(steps);

        long endTime = System.currentTimeMillis();
        log("Simulation completed in " + (endTime - startTime)/1000 + " seconds.");
    }

    private static void log(String msg) {
    	System.out.println("[" + System.currentTimeMillis() + "] " + msg);
    }
}
