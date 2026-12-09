Concurrent Systems a.y. 2026-2027 - ISI LM UNIBO - Cesena Campus

# Assignment #02

v0.9.0-20261105

The assignment is about the design and development of concurrent program implementing the N-Body simulation.

### Description 

In physics, the [*n-body problem*](https://en.wikipedia.org/wiki/N-body_problem) is the problem of predicting the individual motions of a group of celestial objects interacting with each other gravitationally. The classical physical problem can be stated as follows:

*Each particle in a system of a finite number of particles is subjected to a Newtonian gravitational attraction from all the other particles, and to no other forces. If the initial state of the system is given, how will the particles move?*

In the following we consider a simulation approach to solve the problem, based on the following algorithm (in pseudo-code):

```
vt = 0;     /* virtual time */         
dt  = 0.01; /* time increment at each iteration */

initialize a set of bodies b (position, mass, velocity)

loop {
    
    For each body b[i]:
      compute total force exerted by other bodies b[j]
      compute the instant acceleration, given the total force and mass
      update body velocity, given the acceleration and the virtual time elapsed dt   
    
    Update bodies positions, given the velocity and virtual time elapsed dt
    vt = vt + dt;   
    Display current stage;  /* if visualisation is required */
}

```

A simple sequential implementation is available on the repo `sisco.ass2.n_body_seq`. In this implementation, bodies lives in a 2D space and there are two versions: without visualisation (`sisco.ass2.n_body_seq.SimulationMain`) and with a simple GUI visualisation (`sisco.ass2.n_body_seq.SimulationMainWithGUI`). 

### The assignment

We want to develop a concurrent version of the simulation, in two steps described in the following. 

1) First step: we want to develop a concurrent version without visualisation and interaction with the user, focusing only on performances.  

    The concurrent program should be able to run a simulation with a certain number of bodies N (initialised randomly), for a number of simulation steps M. 

    In this case, two different implementations must be developed:
    - One based on Java **multithreaded programming**, using only default/platform threads;
    - One based on a **Task-based** approach, using Java **Executor Framework**.

    The concurrent programs should be designed according the principles studied during the course, promoting modularity, encapsulation as well as performance, reactivity. For enabling/managing interaction among active components/threads, high-level constructs such as monitors should be preferably used (vs. low-level mechanisms) when possible, providing your own implementation.

2) Second step, we want to develop a version with a GUI that allow to: 
    - visualize every step of the simulation, and
    - start, stop, suspend, execute step-by-step the simulation.

    For this second point, only one implementation is requested (no constraints about it).

The documentation can be provided as a report (either in *.md or *.pdf), including:
  - A brief analsysis of the problem, focusing in particular those aspects that are relevant from a concurrency point of view
  - A brief description of the adopted design, the architecture (structure) and the behaviour
    - for the behaviour, a model based on FSP should be included, identifying some correctness properties
  - Performance tests -- only for step 1 (no GUI), to show: 
    - if/how performances are improved compared with a sequential version
    - if/how performances scale with the number of available cores 
  - Verification of the program using model-checking -- only for step 1 (no GUI), multithreaded programming version (no Executors)
    - using JPF applied with a simplified version of the program.

### The deliverable

The deliverable must be a zipped folder `Assignment-02`, to be submitted on the course web site, including:  
- `src` directory with sources
- `doc` directory with the report






## Platform-thread implementation

The project owns its reusable model in `shared`: `Body`, `P2d`,
`V2d`, `InfiniteForceException`, and `NullVectorException`. These classes were
adapted from the professor's source and are shared by the sequential reference
and platform-thread version, and are available for the future executor and GUI
versions. No dependency on the separate course repository is required. The gravitational formula,
time step (`0.001`), contribution order, and coincident-position behavior are preserved.

A fixed set of platform workers owns disjoint ranges of bodies. At every step,
workers update velocities, meet at a custom monitor barrier, update positions,
and meet at the barrier again. The barrier uses `synchronized`, `wait`,
`notifyAll`, and a generation counter. A worker failure aborts the barrier so
that its peers are not left waiting forever. The caller joins every worker.

With JDK 21, compile from this project directory:

```sh
mvn compile
```

Run the headless platform version (arguments: bodies, steps, workers):

```sh
java -cp target/classes n_body_platform.SimulationMain 100 20 4
```

Without arguments, the defaults are 5000 bodies, 100 steps, and the available
processor count. Workers are capped at the body count (one worker for an empty
system). Initialization takes a deep copy; the snapshot getter also returns
copies. Do not mutate input bodies while initialization is copying them.

FSP, JPF, performance benchmarks, the executor version, and interactive GUI
controls are deferred to later work.


## Task-based implementation

`n_body_task_based` uses a fixed `ExecutorService` and the existing `shared`
model. Each task owns a body range and executes one phase of one simulation step.
The caller uses `invokeAll` and `Future.get` to complete all velocity updates
before submitting position updates, and completes all position updates before
starting the next step. Tasks never wait for other tasks inside the pool.
The pool is closed when the run finishes; task failures are propagated to the caller.
The supplied gravitational calculation and `dt = 0.001` are preserved.

From the project directory, with Java 21:

```sh
mvn compile
java -cp target/classes n_body_task_based.SimulationMain 100 20 4
```

Arguments are body count, step count, and worker count. Defaults are 5000 bodies,
100 steps, and the available processor count. The number of tasks per phase and
pool size are capped at the body count. FSP, JPF, and benchmarks remain deferred.


## Task-based GUI implementation

The `n_body_with_gui` package provides the interactive version, using the existing
`shared` physics model. Compile with JDK 21 and launch from this project directory:

```sh
mvn compile
java -cp target/classes n_body_with_gui.SimulationMain
```

Set the body count, total number of steps, and executor worker count before a run.
The defaults are 500 bodies, 10000 steps, and the available processor count.

- **Start** initializes a new random system and runs continuously. After a run is
  stopped or completed, Start begins a new system. The previous frame remains
  visible until the new initial state is ready.
- **Suspend** pauses at a complete-step boundary. A step already being calculated
  is finished and displayed first. **Resume** continues the same system.
- **Step** advances exactly one full iteration and remains suspended. From Ready,
  Stopped, or Completed, it creates a new system and executes its first step.
- **Stop** ends the run at a complete-step boundary and retains its final display.
- **Zoom** changes only the drawing scale. Use Suspend before minimizing if you
  want to keep viewing each step after restoring the window.

`NBodySimulation` owns a fixed worker pool and reusable range tasks. All velocity
updates finish before position tasks begin; all position tasks finish before the
next step. `SimulationController` runs this loop on a separate single-thread
executor and uses a short monitor for control requests. No calculation, executor
wait, or synchronous drawing call holds that control monitor.

`SimulationSnapshot` contains immutable scalar copies. The EDT never reads live
bodies. The coordinator hands each snapshot to the EDT with `invokeAndWait`, and
`SimulationPanel.paintImmediately` draws that step before the next may begin.
The visible simulation is limited to at most 25 steps per second so each step can
be observed, rather than dropping intermediate frames. Closing the window uses the professor's `WindowAdapter` listener with
`System.exit(-1)` to terminate the entire application immediately. The controller does not need a separate close method.
Stopping a run with the Stop button still closes that run's calculation pool.

The GUI implementation does not change the headless implementations. FSP, JPF,
and performance benchmarks are deferred.


### Simplified GUI assumptions

The GUI assumes valid simulation settings, successful tasks, and no thread
interruption. It does not implement interruption recovery, failure states or
failure dialogs. A minimal exception wrapper remains where Java requires checked
exceptions to be handled. The spinners still commit and validate edited text.
Automatic minimize/restore coordination has been removed. While the window is
visible, each complete step is drawn synchronously using an immutable snapshot.
The two calculation phases, step-boundary controls, and normal executor cleanup
are retained.
