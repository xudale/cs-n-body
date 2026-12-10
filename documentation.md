## Problem analysis

The body list can be divided into disjoint ranges assigned to different threads. Each thread reads all bodies' positions but updates only the bodies in its assigned range.

Velocity calculations depend on the bodies' positions, so positions must remain unchanged until all velocity updates finish. Position updates use the resulting velocities, which must remain unchanged during that phase. We need a synchronization mechanism to ensure it.

For the GUI, the positions read by the EDT must remain stable while drawing. An immutable snapshot allows drawing to proceed safely while the simulation updates the live bodies. Suspension and single-step execution require coordination between the EDT and the simulation thread. A monitor using `wait()` and `notify()`, or a lock with condition variables, can pause execution at step boundaries and permit exactly one step when requested in the simulation thread, without blocking the EDT.

## Adopted design and architecture

The implementation separates the shared physical model from the mechanisms used to execute the simulation. All three versions use the same `shared.Body`, `P2d`, and `V2d` classes, preserving the professor's supplied numerical calculation and a time increment of `dt = 0.001`. `Body.computeAccelerationBy()` combines the contributions from the other bodies, while velocity and position updates are performed in separate phases. The design assumes positive configuration values, initialization before execution, and normal execution without worker failures or interruptions.

### Structure

| Package | Main components | Responsibility |
| --- | --- | --- |
| `shared` | `Body`, `P2d`, `V2d`, `ExecuteMultipleTaskListAndWait` | Physical state, numerical operations, and a reusable helper for executing consecutive task phases. |
| `n_body_platform_thread` | `SimulationMain`, `NBodySimulation`, `SimulationWorker`, `SimulationBarrier` | Headless simulation using long-lived platform threads and a custom barrier monitor. |
| `n_body_task_based` | `SimulationMain`, `NBodySimulation`, `UpdateVelocitiesTask`, `UpdatePositionsTask` | Headless simulation using a fixed executor pool and reusable tasks. |
| `n_body_with_gui` | `SimulationMain`, `SimulationController`, `NBodySimulation`, `SimulationView`, `SimulationPanel`, `SimulationSnapshot`, `State`, `Settings`, `Listener` | Interactive task-based simulation, execution controls, and Swing visualization. |

For N bodies and P workers, range `i` is assigned using integer division:

```java
int from = i * N / P;
int to = (i + 1) * N / P; // exclusive
```

These contiguous ranges cover the bodies without overlap, including when N is not divisible by P. Every worker reads all positions and masses, but updates only the bodies in its range. In the GUI engine, P is capped at N to avoid empty ranges. No thread adds or removes bodies while a simulation is executing.

### Platform-thread version

`NBodySimulation` creates P `SimulationWorker` instances, starts them, and joins them before returning. Each worker repeats the following sequence for M steps:

```text
Update assigned velocities -> barrier -> update assigned positions -> barrier
```

`SimulationBarrier` is a reusable monitor implemented with `synchronized`, `wait()`, and `notifyAll()`. It records the number of arrivals and the current round. The last arriving worker resets the arrival count, advances the round, and wakes the waiting workers. A waiting worker checks its original round in a `while` loop, preventing it from confusing one barrier use with the next. The monitor also provides memory visibility across phase boundaries.

### Task-based version

The task-based version creates one velocity task and one position task for each range. The task objects are reused across simulation steps. A fixed `ExecutorService` executes them; task objects describe work and do not each require a permanently assigned thread.

`ExecuteMultipleTaskListAndWait.execute()` processes the velocity task list and then the position task list. For each list, `invokeAll()` waits for the tasks to finish, and `Future.get()` retrieves their outcomes. Consequently, the next phase cannot begin until the current phase has completed. Tasks never wait at a barrier inside the pool, avoiding a dependency on queued tasks obtaining worker threads. The executor is closed when the headless run ends.

### GUI version

The GUI follows a Model-View-Controller structure. `NBodySimulation` owns the bodies and calculation pool and exposes a one-step operation. `SimulationController` owns the execution loop and control state. `SimulationView` receives button events, and `SimulationPanel` draws the current snapshot. `Settings` groups the input values, `State` identifies the execution state, and `Listener` connects the controller to the view.

Three execution roles cooperate:

- The **EDT** processes user input and accesses Swing components.
- A **single-thread coordinator executor** runs `runSimulation()` and waits when execution is suspended.
- A **fixed calculation pool** performs the velocity and position tasks.

The EDT changes the controller state inside synchronized code. Only the coordinator waits on the controller monitor, so control requests use `notify()` to wake it. The coordinator checks the state and waits between complete steps. Numerical calculation and synchronous drawing remain outside the controller lock.

After each step, the engine creates a `SimulationSnapshot` containing immutable position and radius records. The view receives this snapshot through `Listener.display()`, uses `invokeAndWait()` to hand it to the EDT, and calls `paintImmediately()` before returning. This presents each step while the window is visible without exposing mutable bodies to the EDT. State-only component updates use `invokeLater()`. A short timed wait paces continuous execution; it does not guarantee an exact frame rate.

Start creates a new run from `READY`, `STOPPED`, or `COMPLETED`, and resumes the existing run from `PAUSED`. Suspend changes `RUNNING` to `SUSPENDING`; the coordinator enters `PAUSED` at the next step boundary. Step enters `STEPPING`, permits one complete iteration, and then pauses unless the run has completed. Stop enters `STOPPING`, allows an already admitted step to finish, and terminates the run. The calculation executor closes before the state becomes `STOPPED` or `COMPLETED`. Closing the window terminates the application using the professor's `WindowAdapter` and `System.exit(-1)`.

## Behaviour model and correctness properties

The following FSP models describe synchronization and control flow. They abstract numerical values, individual body accesses, task scheduling details, initialization, and frame timing. They assume that computations and EDT drawing finish normally. They describe the intended protocol rather than proving the Java implementation or its numerical accuracy.

### Simulation-phase model

Two representative workers are sufficient to illustrate the phase dependencies. `velocity[i]` represents worker i's velocity-phase work, and `position[i]` its position-phase work. Both workers share `velocities_ready` and `positions_ready`: in parallel composition, each shared action requires both participants to be ready. These rendezvous abstract the two barrier waits in the platform version, or the coordinator's completion waits in the executor version.

```fsp
WORKER(ID=1) =
    (velocity[ID] -> velocities_ready ->
     position[ID] -> positions_ready -> WORKER).

||PHASE_SYSTEM = (WORKER(1) || WORKER(2)).

property PHASE_ORDER =
    (velocity[1] -> V1 | velocity[2] -> V2),
V1 = (velocity[2] -> VELOCITIES_DONE),
V2 = (velocity[1] -> VELOCITIES_DONE),
VELOCITIES_DONE =
    (position[1] -> P1 | position[2] -> P2),
P1 = (position[2] -> PHASE_ORDER),
P2 = (position[1] -> PHASE_ORDER).

||CHECK_PHASES = (PHASE_SYSTEM || PHASE_ORDER).
progress PHASE_PROGRESS = {positions_ready}
```

`PHASE_ORDER` is a safety observer. It permits both velocity actions in either order, followed by both position actions in either order, before another cycle starts. An unexpected action leads to the observer's implicit error state. `CHECK_PHASES` composes the worker system with this observer. `PHASE_PROGRESS` states that complete position phases recur in the cyclic model, under LTSA's progress-analysis assumptions.

The model repeats indefinitely to cover successive steps with a small state space. In Java, the headless loop stops after M steps. The rendezvous assumes the intended barrier semantics; verification of the monitor implementation itself is a separate task.

### GUI control model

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
