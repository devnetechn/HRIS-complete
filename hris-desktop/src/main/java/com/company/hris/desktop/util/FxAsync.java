package com.company.hris.desktop.util;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.concurrent.Task;

/** Runs blocking work (API calls) off the JavaFX thread and delivers results back onto it. */
public final class FxAsync {

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "hris-api");
        thread.setDaemon(true);
        return thread;
    });

    private FxAsync() {
    }

    public interface Work<T> {
        T call() throws Exception;
    }

    public static <T> Task<T> run(Work<T> work, Consumer<T> onSuccess, Consumer<Throwable> onFailure) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(event -> onSuccess.accept(task.getValue()));
        task.setOnFailed(event -> onFailure.accept(task.getException()));
        EXECUTOR.submit(task);
        return task;
    }

    public static void onFxThread(Runnable action) {
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            Platform.runLater(action);
        }
    }

    public static void shutdown() {
        EXECUTOR.shutdownNow();
    }
}
