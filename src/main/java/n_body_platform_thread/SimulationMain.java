package n_body_platform_thread;

import java.util.Random;

public final class SimulationMain {
    public static void main(String[] args) throws InterruptedException {
        int numberOfBodies = new Random().nextInt(5000) + 1;
        int numberOfSteps = 100;
        int numberOfWorkers = Runtime.getRuntime().availableProcessors() + 1;
        NBodySimulation simulation = new NBodySimulation(numberOfWorkers);
        simulation.initRandom(numberOfBodies);

        long startTime = System.currentTimeMillis();    	
        log("Starting platform-thread simulation: " + numberOfBodies
                + " bodies, " + numberOfSteps + " steps, up to " + numberOfWorkers + " workers");

        simulation.execute(numberOfSteps);

        long endTime = System.currentTimeMillis();
        log("Simulation completed in " + (endTime - startTime)/1000 + " seconds.");
    }

    private static void log(String msg) {
    	System.out.println("[" + System.currentTimeMillis() + "] " + msg);
    }
}
