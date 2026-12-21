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

The GUI model distinguishes an idle coordinator from a step already in progress. `begin_step` admits one complete numerical iteration; `display_step` represents that iteration finishing and its snapshot being presented. Requests received during a busy step lead to pending suspension or stopping, allowing that step to finish. `single_step` is the user's Step command, and `paused` is the coordinator acknowledging suspension.

`IDLE` groups the Java states `READY`, `STOPPED`, and `COMPLETED`, which accept the same commands for a new run. The finite step counter is abstracted: `complete` represents reaching the configured limit at a step boundary. Short cleanup transitions and the initial frame are omitted.

```fsp
GUI = IDLE,
IDLE = (start -> RUNNING | single_step -> ONE),
RUNNING = (begin_step -> BUSY
         | suspend -> PAUSED
         | stop -> IDLE),
BUSY = (display_step -> BOUNDARY
      | suspend -> SUSPENDING
      | stop -> STOPPING),
BOUNDARY = (begin_step -> BUSY
          | complete -> IDLE
          | suspend -> PAUSED
          | stop -> IDLE),
SUSPENDING = (display_step -> SINGLE_BOUNDARY
            | stop -> STOPPING),
PAUSED = (resume -> RUNNING
        | single_step -> ONE
        | stop -> IDLE),
ONE = (begin_step -> ONE_BUSY | stop -> IDLE),
ONE_BUSY = (display_step -> SINGLE_BOUNDARY
          | stop -> STOPPING),
SINGLE_BOUNDARY = (paused -> PAUSED
                 | complete -> IDLE
                 | stop -> IDLE),
STOPPING = (display_step -> IDLE).

property SINGLE_STEP = NORMAL,
NORMAL = (single_step -> ALLOW_ONE
         | {start,resume,stop,complete,begin_step} -> NORMAL),
ALLOW_ONE = (begin_step -> USED
            | single_step -> ALLOW_ONE
            | {start,resume,stop,complete} -> NORMAL),
USED = (single_step -> ALLOW_ONE
       | {start,resume,stop,complete} -> NORMAL).

||CHECK_GUI = (GUI || SINGLE_STEP).
```

`SINGLE_STEP` observes the user commands and `begin_step` actions. After `single_step`, it permits at most one `begin_step` until another command explicitly authorizes work or ends the run. A second unrequested `begin_step` leads to an error. If Stop does not intervene and calculations finish normally, the Step command executes one iteration and returns to a paused or completed state.

### Correctness properties

1. **Phase ordering:** no position-phase work occurs before all velocity-phase work for that iteration has finished. No next-iteration velocity work occurs before all positions have been updated. `PHASE_ORDER` expresses this ordering in the abstract model.
2. **Exclusive update ownership:** each body belongs to exactly one range, so each phase has one writer per updated body. This follows from range partitioning; it is not checked by the field-free FSP models.
3. **Single-step control:** one Step request cannot cause multiple iterations without further authorization. This is expressed by `SINGLE_STEP`.
4. **Suspension and stopping:** once pause is acknowledged, no new step begins before Resume or Step. A Stop request prevents further steps after an already admitted step finishes. The GUI model represents these transitions explicitly.
5. **Consistent visualization:** each displayed snapshot belongs to a completed step and is independent of later mutations. Snapshot copying and EDT-only drawing implement this property; the phase-level FSP model does not check Swing internals.
6. **Progress under normal execution:** workers can repeatedly complete both phases without internal deadlock. A continuously running finite simulation should finish, provided computations terminate and participating threads receive execution time. Waiting for user input in a suspended GUI is intentional, so unconditional simulation progress is not required for the GUI model.

The models above were compiled with the LTSA tool supplied in the course repository. Safety/deadlock analysis of `CHECK_PHASES` and `CHECK_GUI` reported no deadlocks or errors; progress analysis of `CHECK_PHASES` reported no progress violations. These results apply to the stated abstractions only. Java-level JPF verification and performance measurements remain separate, later parts of the report.

FSP syntax reference: [LTSA FSP Language Specification](https://www.doc.ic.ac.uk/ltsa/eclipse/help/appendix_b___fsp_language_spec.htm).
