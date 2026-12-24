package sisco.jpf;

import gov.nasa.jpf.vm.Verify;
import n_body_platform_thread.SimulationBarrier;

public final class VerifyNBodySimulation {
    // The logic is not important, we just need to calculate velocities and positions in a way that is deterministic and can be verified.
    private static void updateVelocity(int[] positions, int[] velocities, int i) {
        int acceleration = 0;
        for (int j = 0; j < positions.length; j++) {
            if (j != i) {
                acceleration += positions[j] - positions[i];
            }
        }
        velocities[i] += acceleration;
    }
    // not important, too
    private static void updatePosition(int[] positions, int[] velocities, int i) {
        positions[i] += velocities[i];
    }

    private static final class Worker extends Thread {
        private final int id;
        private final int from;
        private final int to;
        private final int numberOfSteps;
        private final int[] positions;
        private final int[] velocities;
        private final int[] positionSteps;
        private final int[] velocitySteps;
        private final boolean[] finished;
        private final SimulationBarrier barrier;

        Worker(int id, int numberOfWorkers, int numberOfSteps,
               int[] positions, int[] velocities, int[] positionSteps,
               int[] velocitySteps, boolean[] finished, SimulationBarrier barrier) {
            this.id = id;
            this.from = id * positions.length / numberOfWorkers;
            this.to = (id + 1) * positions.length / numberOfWorkers;
            this.numberOfSteps = numberOfSteps;
            this.positions = positions;
            this.velocities = velocities;
            this.positionSteps = positionSteps;
            this.velocitySteps = velocitySteps;
            this.finished = finished;
            this.barrier = barrier;
        }

        @Override
        public void run() {
            try {
                for (int step = 0; step < numberOfSteps; step++) {
                    for (int i = from; i < to; i++) {
                        for (int j = 0; j < positions.length; j++) {
                            assert positionSteps[j] == step
                                    : "Positions are not stable for the velocity phase";
                        }
                        updateVelocity(positions, velocities, i);
                        velocitySteps[i] = step + 1;
                    }
                    barrier.await();

                    for (int i = from; i < to; i++) {
                        for (int j = 0; j < velocities.length; j++) {
                            assert velocitySteps[j] == step + 1
                                    : "Velocity phase did not finish before position update";
                        }
                        updatePosition(positions, velocities, i);
                        positionSteps[i] = step + 1;
                    }
                    barrier.await();
                }
                finished[id] = true;
            } catch (InterruptedException ex) {
                throw new AssertionError("Interruption is outside the model assumptions", ex);
            }
        }
    }

    public static void main(String[] args) throws InterruptedException {
        int numberOfBodies = Verify.getInt(2, 3);
        int numberOfWorkers = Verify.getInt(1, 3);
        int numberOfSteps = Verify.getInt(2, 3);
 
        int[] positions = new int[numberOfBodies];
        int[] velocities = new int[numberOfBodies];
        int[] positionSteps = new int[numberOfBodies];
        int[] velocitySteps = new int[numberOfBodies];
        boolean[] finished = new boolean[numberOfWorkers];
        int[] expectedPositions = new int[numberOfBodies];
        int[] expectedVelocities = new int[numberOfBodies];
        for (int i = 0; i < numberOfBodies; i++) {
            positions[i] = i + 1;
            expectedPositions[i] = i + 1;
        }
 
        for (int step = 0; step < numberOfSteps; step++) {
            for (int i = 0; i < numberOfBodies; i++) {
                updateVelocity(expectedPositions, expectedVelocities, i);
            }
            for (int i = 0; i < numberOfBodies; i++) {
                updatePosition(expectedPositions, expectedVelocities, i);
            }
        }

        SimulationBarrier barrier = new SimulationBarrier(numberOfWorkers);
        Worker[] workers = new Worker[numberOfWorkers];
        for (int i = 0; i < numberOfWorkers; i++) {
            workers[i] = new Worker(i, numberOfWorkers, numberOfSteps,
                    positions, velocities, positionSteps, velocitySteps,
                    finished, barrier);
            workers[i].start();
        }
        for (Worker worker : workers) {
            worker.join();
        }
        for (boolean workerFinished : finished) {
            assert workerFinished : "A worker failed to finish";
        }
        for (int i = 0; i < numberOfBodies; i++) {
            assert positionSteps[i] == numberOfSteps : "Missing position update";
            assert velocitySteps[i] == numberOfSteps : "Missing velocity update";
            assert positions[i] == expectedPositions[i] : "Position differs from reference";
            assert velocities[i] == expectedVelocities[i] : "Velocity differs from reference";
        }
    }
}
