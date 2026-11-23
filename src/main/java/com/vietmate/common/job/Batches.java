package com.vietmate.common.job;

import org.slf4j.Logger;
import org.springframework.transaction.support.TransactionOperations;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Runs a job's work in batches, one transaction per batch (R4 IV.4): a batch that fails is rolled back and logged at WARN,
 * the batches before it stay done and its rows are picked up again by the next run. Owner: Tỉnh.
 */
public final class Batches {

    public static final int DEFAULT_SIZE = 200;

    private Batches() {
    }

    /** What one run did: rows handled in the batches that committed, and how many batches failed. */
    public record Result(int done, int failedBatches) {
    }

    /**
     * @param work handles one batch of ids inside its transaction and returns how many rows it changed
     */
    public static <T> Result run(String job, List<T> ids, int size, TransactionOperations tx, ToIntFunction<List<T>> work, Logger log) {
        int done = 0;
        int failed = 0;
        for (List<T> batch : partition(ids, size)) {
            try {
                Integer n = tx.execute(status -> work.applyAsInt(batch));
                done += n == null ? 0 : n;
            } catch (RuntimeException e) {
                failed++;
                log.warn("{}: a batch of {} row(s) failed and was rolled back; it is retried on the next run ({})",
                        job, batch.size(), e.toString());
            }
        }
        return new Result(done, failed);
    }

    static <T> List<List<T>> partition(List<T> ids, int size) {
        List<List<T>> out = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += size) {
            out.add(List.copyOf(ids.subList(i, Math.min(i + size, ids.size()))));
        }
        return out;
    }
}
