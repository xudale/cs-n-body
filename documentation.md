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


