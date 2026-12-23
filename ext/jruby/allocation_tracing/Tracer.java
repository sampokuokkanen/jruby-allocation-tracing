package allocation_tracing.jruby;

import allocation_tracing.Hook;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import org.jruby.Finalizable;
import org.jruby.Ruby;
import org.jruby.RubyBasicObject;
import org.jruby.runtime.ThreadContext;
import org.jruby.runtime.backtrace.RubyStackTraceElement;
import org.jruby.runtime.backtrace.TraceType;

/** Where the objects of one runtime were allocated. Holds the objects weakly. */
public final class Tracer implements BiConsumer<Object, Object> {
    public record Site(String path, int line, long generation) {}

    private static final class Key extends WeakReference<Object> {
        private final int hash;

        Key(Object object, ReferenceQueue<Object> queue) {
            super(object, queue);
            hash = System.identityHashCode(object);
        }

        @Override
        public int hashCode() { return hash; }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            Object object = get();
            return object != null && other instanceof Key key && key.get() == object;
        }
    }

    private final Ruby runtime;
    private final List<GarbageCollectorMXBean> collectors = ManagementFactory.getGarbageCollectorMXBeans();
    private final ReferenceQueue<Object> collected = new ReferenceQueue<>();
    private final ConcurrentHashMap<Key, Site> sites = new ConcurrentHashMap<>();
    // looking up the caller can allocate
    private final ThreadLocal<Boolean> recording = new ThreadLocal<>();
    // the runtime holds it weakly, so it needs this field
    private final Finalizable atExit = this::close;
    private int depth;

    public Tracer(Ruby runtime) {
        this.runtime = runtime;
        runtime.addInternalFinalizer(atExit);
    }

    // the hook would keep a runtime that ended while tracing alive
    private synchronized void close() throws Exception {
        depth = 0;
        Hook.stop(RubyBasicObject.class, this);
        sites.clear();
    }

    public synchronized void start() throws Exception {
        if (depth == 0) Hook.start(RubyBasicObject.class, new ConstructorPatch(RubyBasicObject.class), this);
        depth++;
    }

    public synchronized void stop() throws Exception {
        if (depth == 0) return;
        if (--depth == 0) Hook.stop(RubyBasicObject.class, this);
    }

    @Override
    public void accept(Object allocatedIn, Object object) {
        if (allocatedIn != runtime || recording.get() != null) return;
        // a Java thread that is not running Ruby is not adopted just to record its allocations
        Reference<ThreadContext> reference = runtime.getThreadService().get();
        ThreadContext context = reference == null ? null : reference.get();
        if (context == null) return;

        recording.set(true);
        try {
            for (Reference<?> key; (key = collected.poll()) != null; ) sites.remove(key);
            RubyStackTraceElement caller = caller(context);
            Site site = caller == null ? new Site(null, 0, generation()) :
                    new Site(caller.getFileName(), caller.getLineNumber(), generation());
            sites.put(new Key(object, collected), site);
        } finally {
            recording.remove();
        }
    }

    // what caller_locations(0, 1) sees
    private RubyStackTraceElement caller(ThreadContext context) {
        return ThreadContext.WALKER.walk(frames -> {
            RubyStackTraceElement[] caller = new RubyStackTraceElement[1];
            TraceType.Gather.CALLER.getBacktraceData(context, frames).yieldPartialBacktrace(runtime, element -> {
                caller[0] = element;
                return false;
            });
            return caller[0];
        });
    }

    // GC.count
    private long generation() {
        long count = 0;
        for (GarbageCollectorMXBean collector : collectors) count += Math.max(0, collector.getCollectionCount());
        return count;
    }

    public Site site(Object object) { return sites.get(new Key(object, null)); }
    public void clear() { sites.clear(); }
    public int size() { return sites.size(); }
}
