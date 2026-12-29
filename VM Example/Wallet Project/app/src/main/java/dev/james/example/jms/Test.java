package dev.james.example.jms;

import io.james.runtime.JamesVM;
import java.io.IOException;

/** Call on a worker thread after JamesIntegrity has verified the installed release. */
public final class Test implements AutoCloseable {
    private final JamesVM.Balance coins;
    public Test() throws IOException {
        JamesVM vm = JamesVM.open("Test");
        coins = vm.protect(vm.run("initial"), 0, Long.MAX_VALUE);
    }
    public long balance() { return coins.read(); }
    public long reward(long level) { return coins.apply("reward", level); }
    public long buy() { return coins.apply("purchase"); }
    @Override public void close() { coins.close(); }
}
