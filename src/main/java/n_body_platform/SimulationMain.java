package n_body_platform;

public final class SimulationMain {
    public static void main(String[] args) throws InterruptedException {
        int bodies = 5000;
        int steps = 100;
        int numberOfWorkers = Runtime.getRuntime().availableProcessors() + 1;
        NBodySimulation simulation = new NBodySimulation(numberOfWorkers);
        simulation.initRandom(bodies);

        long startTime = System.currentTimeMillis();    	
        log("Starting platform-thread simulation: " + bodies
                + " bodies, " + steps + " steps, up to " + numberOfWorkers + " workers");

        simulation.execute(steps);

        long endTime = System.currentTimeMillis();
        log("Simulation completed in " + (endTime - startTime)/1000 + " seconds.");
    }

    private static void log(String msg) {
    	System.out.println("[" + System.currentTimeMillis() + "] " + msg);
    }
}
