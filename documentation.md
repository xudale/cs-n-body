# Assignment 02: Concurrent N-Body Simulation

**Authors:** Pengyue Xu · Manting Cai · Liang Zhao

## Problem analysis

The body list can be divided into disjoint ranges assigned to different threads. Each thread reads all bodies' positions but updates only the bodies in its assigned range.

Velocity calculations depend on the bodies' positions, so positions must remain unchanged until all velocity updates finish. Position updates use the resulting velocities, which must remain unchanged during that phase. We need a synchronization mechanism to ensure it.

For the GUI, the positions read by the EDT must remain stable while drawing. An immutable snapshot allows drawing to proceed safely while the simulation updates the live bodies. Suspension and single-step execution require coordination between the EDT and the simulation thread. A monitor using `wait()` and `notify()`, or a lock with condition variables, can pause execution at step boundaries and permit exactly one step when requested in the simulation thread, without blocking the EDT.

## Adopted design and architecture

The implementation is based on `sisco.ass2.n_body_seq`, `sisco.monitors.ex_barrier` and `sisco.executors.matmul`. 

### Structure

| Package | Main components | Responsibility |
| --- | --- | --- |
| `shared` | `Body`, `P2d`, `V2d`, `ExecuteMultipleTaskListAndWait` | The Body class and a helper for executing tasks synchronously. |
| `n_body_platform_thread` | `SimulationMain`, `NBodySimulation`, `SimulationWorker`, `SimulationBarrier` | Headless simulation using platform threads and a custom barrier monitor. |
| `n_body_task_based` | `SimulationMain`, `NBodySimulation`, `UpdateVelocitiesTask`, `UpdatePositionsTask` | Headless simulation using a fixed executor pool and reusable tasks. |
| `n_body_with_gui` | `SimulationMain`, `SimulationController`, `NBodySimulation`, `SimulationView`, `SimulationPanel` | Interactive task-based simulation |

### Platform-thread version

`NBodySimulation` creates N `SimulationWorker` instances, starts them. Each worker repeats the following sequence for M steps:

```text
Update assigned velocities -> barrier -> update assigned positions -> barrier
```

`SimulationBarrier` is a reusable monitor implemented with `synchronized`, `wait()`, and `notifyAll()`. It records the number of arrivals and the current round. The last arriving worker resets the arrival count, advances the round, and wakes the waiting workers. A waiting worker checks its original round in a `while` loop, preventing it from confusing one barrier use with the next.

![Platform-thread simulation diagram](platformThread.png)

### Task-based version

The task-based version creates one velocity task and one position task for each range. The task objects are reused across simulation steps. A fixed `ExecutorService` executes them; task objects describe work and do not each require a permanently assigned thread.

`ExecuteMultipleTaskListAndWait.execute()` processes the velocity task list and then the position task list. For each list, `invokeAll()` waits for the tasks to finish, and `Future.get()` retrieves their outcomes. 

![Task-based simulation diagram](taskBased.png)

### GUI version

The GUI is a combination of `n_body_task_based` and `sisco.ass2.n_body_seq`.

- The **EDT** processes user input and accesses Swing components.
- A **single-thread coordinator executor** runs `runSimulation()` and waits when execution is suspended.
- A **fixed thread pool** performs the velocity and position tasks.
- The suspend and resume operations are implemented by calling `wait()` and `notify()`.

![Task-based simulation diagram](gui.png)

## FSP and correctness properties

The following FSP models describe synchronization and control flow. They abstract numerical values, individual body accesses, task scheduling details, initialization, and frame timing. They assume that computations and EDT drawing finish normally. They describe the intended protocol rather than proving the Java implementation or its numerical accuracy.

### Without visualisation

The following code was copied from `headless.lts`.

```fsp
const True = 1 
WORKER(THREAD_ID=0) =
    (update_velocities[THREAD_ID] ->
     ready_to_update_positions ->
     update_positions[THREAD_ID] ->
     ready_to_update_velocities ->
     WORKER).

||CONCURRENT_SYSTEM = (WORKER(1) || WORKER(2)).

property READY_TO_UPDATE_VELOCITIES = (update_velocities[1] -> V1 | update_velocities[2] -> V2),
V1 = (update_velocities[2] -> READY_TO_UPDATE_POSITIONS),
V2 = (update_velocities[1] -> READY_TO_UPDATE_POSITIONS),
READY_TO_UPDATE_POSITIONS = (update_positions[1] -> P1 | update_positions[2] -> P2),
P1 = (update_positions[2] -> READY_TO_UPDATE_VELOCITIES),
P2 = (update_positions[1] -> READY_TO_UPDATE_VELOCITIES).

||CHECK_SYSTEM = (CONCURRENT_SYSTEM || READY_TO_UPDATE_VELOCITIES).
progress REPETITION = {ready_to_update_positions, ready_to_update_velocities}

fluent V1_DONE = <update_velocities[1], ready_to_update_velocities>
fluent V2_DONE = <update_velocities[2], ready_to_update_velocities>
fluent P1_DONE = <update_positions[1], ready_to_update_positions> initially True
fluent P2_DONE = <update_positions[2], ready_to_update_positions> initially True

assert VELOCITY_THEN_POSITION = []((update_positions[1] || update_positions[2]) -> (V1_DONE && V2_DONE))
assert POSITION_THEN_VELOCITY = []((update_velocities[1] || update_velocities[2]) -> (P1_DONE && P2_DONE))
assert REPETITION_POSITION = []<>ready_to_update_positions
assert REPETITION_VELOCITY = []<>ready_to_update_velocities
```

### GUI

The following code was copied from `GUI.lts`.

```fsp
// first component, coordinator
SIMULATION_CONTROLLER = READY,
READY = (start -> RUNNING | step -> STEPPING),
RUNNING = (wake_up -> 
            start_calculation -> 
            end_calculation -> 
            add_new_frame -> 
            finish_updating_frame ->
            RUNNING
            | suspend -> 
            SUSPENDING 
            | stop -> 
            STOPPING),
STEPPING = (start_calculation ->
            end_calculation ->
            add_new_frame ->
            finish_updating_frame ->
            PAUSED),
SUSPENDING = (wake_up -> PAUSED | stop -> STOPPING),
PAUSED = (resume -> RUNNING | step -> STEPPING | stop -> STOPPING),
STOPPING = (wake_up -> READY).
// second component, EDT
EDT = (add_new_frame -> 
        display_new_frame -> 
        finish_updating_frame -> EDT).
// third component, thread pool
WORKER(THREAD_ID=0) =
    (start_calculation -> 
     update_velocities[THREAD_ID] ->
     ready_to_update_positions ->
     update_positions[THREAD_ID] ->
     ready_to_update_velocities ->
     end_calculation -> 
     WORKER).
||THREAD_POOL = (WORKER(1) || WORKER(2)).
// the combination of the coordinator, the EDT, and the thread pool
||CONCURRENT_SYSTEM = (SIMULATION_CONTROLLER || EDT || THREAD_POOL).
//correntness properties
property CYCLE = (start_calculation -> 
    ready_to_update_positions ->
    ready_to_update_velocities ->
    end_calculation ->
    add_new_frame ->
    display_new_frame ->
    finish_updating_frame ->
    CYCLE).
||CHECK_SYSTEM = (CONCURRENT_SYSTEM || CYCLE).
assert CALCULATION_COMPLETION =
    [](start_calculation -> <>end_calculation)

assert FRAME_UPDATE_COMPLETION =
    [](add_new_frame -> <>finish_updating_frame)

assert CYCLE_COMPLETION =
    [](start_calculation -> <>finish_updating_frame)
```

## Performance tests

The experiments compare the sequential, platform-thread, and task-based implementations without the GUI. They measure speedup over sequential execution and scalability as the worker count increases.

### Environment and configuration

| Item | Value |
| --- | --- |
| Mac model | MacBook Pro, 2020 |
| CPU model | 2 GHz Quad-Core Intel Core i5 |
| Physical CPU cores | 4 |
| Logical processors | 8 |
| Memory | 16GB |
| macOS version | 26.7.3 |
| Java version and JVM | 21.0.11 |

### Experiment 1: comparison with sequential execution
Each simulation is run five times with 500 simulation steps. All execution times are in seconds. The reported mean is the arithmetic average of the five runs.

| Bodies | Implementation | Workers | Run 1 | Run 2 | Run 3 | Run 4 | Run 5 | Mean time (s) | Speedup |
| ---: | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1000 | Sequential | 1 | 4 | 3 | 3 | 4 | 4 | 3.6 | 1.00 |
| 1000 | Platform threads | 9 | 1 | 1 | 2 | 3 | 2 | 1.8 | 2.00 |
| 1000 | Task-based | 9 | 2 | 1 | 2 | 1 | 3 | 1.8 | 2.00 |
| 3000 | Sequential | 1 | 34 | 35 | 34 | 34 | 35 | 34.4 | 1.00 |
| 3000 | Platform threads | 9 | 16 | 12 | 16 | 15 | 15 | 14.8 | 2.32 |
| 3000 | Task-based | 9 | 12 | 12 | 14 | 12 | 16 | 13.2 | 2.61 |
| 5000 | Sequential | 1 | 107 | 107 | 109 | 100 | 109 | 106.4 | 1.00 |
| 5000 | Platform threads | 9 | 39 | 41 | 41 | 42 | 45 | 41.6 | 2.56 |
| 5000 | Task-based | 9 | 45 | 40 | 42 | 39 | 40 | 41.2 | 2.58 |

```text
Speedup = sequential mean time / concurrent mean time
```

### Experiment 2: scalability with worker count

The number of bodies is 3000 and the number of steps is 500. Speedup is calculated against the sequential mean of 34.4 seconds from Experiment 1.

| Implementation | Workers | Run 1 | Run 2 | Run 3 | Run 4 | Run 5 | Mean time (s) | Speedup | Efficiency (%) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Platform threads | 1 | 32 | 34 | 34 | 34 | 33 | 33.4 | 1.03 | 102.99% |
| Platform threads | 2 | 17 | 17 | 17 | 17 | 17 | 17 | 2.02 | 101.18% |
| Platform threads | 4 | 9 | 10 | 10 | 10 | 11 | 10 | 3.44 | 86.00% |
| Platform threads | 8 | 10 | 10 | 10 | 10 | 9 | 9.8 | 3.51 | 43.88% |
| Platform threads | 9 | 10 | 10 | 10 | 10 | 10 | 10 | 3.44 | 38.22% |
| Platform threads | 16 | 9 | 10 | 10 | 10 | 10 | 9.8 | 3.51 | 21.94% |
| Task-based | 1 | 33 | 34 | 34 | 35 | 34 | 34 | 1.01 | 101.18% |
| Task-based | 2 | 17 | 17 | 17 | 17 | 17 | 17 | 2.02 | 101.18% |
| Task-based | 4 | 10 | 11 | 11 | 11 | 12 | 11 | 3.13 | 78.18% |
| Task-based | 8 | 9 | 9 | 9 | 9 | 10 | 9.2 | 3.74 | 46.74% |
| Task-based | 9 | 10 | 10 | 10 | 10 | 10 | 10 | 3.44 | 38.22% |
| Task-based | 16 | 9 | 9 | 9 | 9 | 10 | 9.2 | 3.74 | 23.37% |

```text
Speedup(P) = sequential mean time / concurrent mean time(P)
Efficiency(P) = Speedup(P) / P × 100%
```

### Conclusions

Both concurrent implementations improve performance compared with the sequential version. In Experiment 1, both achieve a speedup of 2.00 with 1000 bodies. With 3000 bodies, the platform-thread and task-based versions achieve speedups of 2.32 and 2.61 respectively. With 5000 bodies, they achieve speedups of 2.56 and 2.58 respectively. 

Experiment 2 shows that most of the improvement is obtained by increasing the worker count from one to four. With four workers, the platform-thread version achieves a speedup of 3.44 and the task-based version 3.13. Increasing to eight workers provides smaller additional gains: 3.51 and 3.74 respectively. Sixteen workers produce the same mean times as eight workers, and nine workers do not improve on eight. Additional workers do not provide proportional additional computing capacity.

## JPF verification

A simplified model of the headless platform-thread version is implemented in `src/main/java/sisco/jpf/VerifyNBodySimulation.java`. It uses ordinary threads and the actual `n_body_platform_thread.SimulationBarrier`. 

### Running inside the container

Based on the `README.md` files in lab-activity-06 and lab-activity-07. After run

```bash
docker-compose run --rm -v /Users/apple/Documents/ConcurrentSystems/cs-n-body:/home/sisco-jpf jpf-dev
```

to start a container. In the container, change the current directory to `/home/sisco-jpf`, then run

```bash
javac   -d /home/sisco-jpf/target/classes   -classpath /home/sisco-jpf/target/classes:/home/sisco-jpf/lib/jpf.jar   /home/sisco-jpf/src/main/java/n_body_platform_thread/SimulationBarrier.java   /home/sisco-jpf/src/main/java/sisco/jpf/*.java
java -jar /home/jpf-core/build/RunJPF.jar   src/main/java/sisco/jpf/VerifyNBodySimulation.jpf
```

### Results and 

![Task-based simulation diagram](jpf.png)
