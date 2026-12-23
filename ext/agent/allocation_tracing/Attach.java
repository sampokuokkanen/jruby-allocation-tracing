package allocation_tracing;

import com.sun.tools.attach.VirtualMachine;

/** Run in a child JVM, because a JVM may not attach to itself by default. Arguments: pid, agent jar. */
public final class Attach {
    public static void main(String[] args) throws Exception {
        VirtualMachine vm = VirtualMachine.attach(args[0]);
        try {
            vm.loadAgent(args[1]);
        } finally {
            vm.detach();
        }
    }
}
