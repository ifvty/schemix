package net.ifvty.schemix.op;

/** Body of an operation. */
@FunctionalInterface
public interface Task<T> {
    T run(TaskContext ctx) throws Exception;
}
