package allocation_tracing;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The agent, and the method that patched constructors call. It lives in the bootstrap class loader, so that every
 * copy of JRuby in the JVM can reach it, and knows nothing about JRuby.
 */
public final class Hook {
    public interface Patcher extends ClassFileTransformer {
        /** Throws unless the last transformation worked. The JVM ignores what a transformer throws. */
        void verify() throws Exception;
    }

    private record Patch(ClassFileTransformer transformer, List<BiConsumer<Object, Object>> sinks) {}

    private static final Map<Class<?>, Patch> PATCHES = new HashMap<>();
    private static volatile Instrumentation instrumentation;
    @SuppressWarnings("unchecked")
    private static volatile BiConsumer<Object, Object>[] sinks = new BiConsumer[0];

    public static void premain(String args, Instrumentation inst) { instrumentation = inst; }
    public static void agentmain(String args, Instrumentation inst) { instrumentation = inst; }

    /** Called by patched constructors. */
    public static void allocated(Object runtime, Object object) {
        for (BiConsumer<Object, Object> sink : sinks) sink.accept(runtime, object);
    }

    /** Sends allocations to sink, patching target with patcher unless another sink already did. */
    public static synchronized void start(Class<?> target, Patcher patcher,
                                          BiConsumer<Object, Object> sink) throws Exception {
        Patch patch = PATCHES.get(target);
        if (patch == null) {
            patch = new Patch(patcher, new ArrayList<>());
            instrumentation.addTransformer(patcher, true);
            try {
                instrumentation.retransformClasses(target);
                patcher.verify();
            } catch (Throwable t) {
                instrumentation.removeTransformer(patcher);
                throw t;
            }
            PATCHES.put(target, patch);
        }
        patch.sinks.add(sink);
        updateSinks();
    }

    /** Undoes start, and restores target when no sink is left for it. */
    public static synchronized void stop(Class<?> target, BiConsumer<Object, Object> sink) throws Exception {
        Patch patch = PATCHES.get(target);
        if (patch == null || !patch.sinks.remove(sink)) return;
        updateSinks();
        if (!patch.sinks.isEmpty()) return;
        PATCHES.remove(target);
        instrumentation.removeTransformer(patch.transformer);
        instrumentation.retransformClasses(target);
    }

    @SuppressWarnings("unchecked")
    private static void updateSinks() {
        sinks = PATCHES.values().stream().flatMap(p -> p.sinks.stream()).toArray(BiConsumer[]::new);
    }
}
