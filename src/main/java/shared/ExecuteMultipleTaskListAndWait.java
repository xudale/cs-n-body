package shared;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

public class ExecuteMultipleTaskListAndWait {
public static void execute(ExecutorService executor, List<List<Callable<Void>>> taskLists) {
        try {
            for (List<Callable<Void>> taskList : taskLists) {
                List<Future<Void>> results = executor.invokeAll(taskList);
                for (Future<Void> result : results) {
                    result.get();
                }
            }
        } catch (Exception ex) {
            executor.shutdownNow();
            System.err.println("Simulation interrupted: " + ex.getMessage());
        }
    }
}
