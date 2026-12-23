import java.io.File;
import java.net.*;

/** java Loaders.java jruby.jar lib : JRuby in two separate class loaders, and two runtimes in one of them. */
public class Loaders {
    static boolean failed;
    static ClassLoader loader(String jar) throws Exception {
        return new URLClassLoader(new URL[] {new File(jar).toURI().toURL()}, ClassLoader.getPlatformClassLoader());
    }
    static Object runtime(ClassLoader l) throws Exception {
        Thread.currentThread().setContextClassLoader(l);
        return l.loadClass("org.jruby.Ruby").getMethod("newInstance").invoke(null);
    }
    static String eval(Object rt, String s) throws Exception {
        Thread.currentThread().setContextClassLoader(rt.getClass().getClassLoader());
        return rt.getClass().getMethod("evalScriptlet", String.class).invoke(rt, s).toString();
    }
    static void check(String what, String got, String want) {
        failed |= !got.equals(want);
        System.out.println((got.equals(want) ? "ok   " : "FAIL ") + what + ": " + got);
    }
    public static void main(String[] a) throws Exception {
        String setup = "$: << '" + a[1] + "'; require 'jruby/allocation_tracing'; ObjectSpace.trace_object_allocations_start; nil";
        String line = "\n\no = Object.new; ObjectSpace.allocation_sourceline(o).inspect";
        String size = "JRuby::AllocationTracing.tracer.size.to_s";
        ClassLoader one = loader(a[0]), two = loader(a[0]);
        Object r1 = runtime(one), r2 = runtime(two), r3 = runtime(two);
        check("separate copies", "" + (r1.getClass() != r2.getClass()), "true");
        check("two runtimes on one copy", "" + (r2.getClass() == r3.getClass()), "true");
        for (Object r : new Object[] {r1, r2, r3}) { eval(r, setup); check("traced", eval(r, line), "3"); }
        String before = eval(r2, "GC.disable; 0.to_s; " + size);
        eval(r1, "$k = Array.new(5000) { Object.new }; nil"); eval(r3, "$k = Array.new(5000) { Object.new }; nil");
        int grown = Integer.parseInt(eval(r2, size)) - Integer.parseInt(before);
        check("others' 10000 objects not recorded here", "" + (grown < 100), "true");
        eval(r2, "ObjectSpace.trace_object_allocations_stop; nil");
        check("stopped", eval(r2, line), "nil");
        check("same copy still traced", eval(r3, line), "3");
        check("other copy still traced", eval(r1, line), "3");
        Object r4 = runtime(two);
        eval(r4, setup);
        eval(r4, "Object.new; nil");
        r4.getClass().getMethod("tearDown").invoke(r4);
        var ended = new java.lang.ref.WeakReference<>(r4);
        r4 = null;
        for (int i = 0; i < 40 && ended.get() != null; i++) { System.gc(); Thread.sleep(50); }
        check("runtime that ended while tracing is collected", "" + (ended.get() == null), "true");
        check("others still traced after that", eval(r3, line), "3");
        System.exit(failed ? 1 : 0);
    }
}
