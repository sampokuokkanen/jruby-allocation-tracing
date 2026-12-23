# frozen_string_literal: true

require 'jruby'
require 'objspace'

module JRuby
  # Finds where objects were allocated, with a Java agent that patches JRuby's
  # base object constructors only while tracing is on.
  module AllocationTracing
    class Error < StandardError; end

    AGENT = File.expand_path('allocation_tracing/agent.jar', __dir__)
    LOCK = Mutex.new
    private_constant :LOCK

    class << self
      def tracer
        @tracer || LOCK.synchronize do
          @tracer ||= begin
            attach unless attached?
            require 'jruby/allocation_tracing/tracer.jar'
            Java::Allocation_tracingJruby::Tracer.new(JRuby.runtime)
          end
        end
      end

      def tracer? = !!@tracer

      def site(object) = @tracer&.site(JRuby.ref(object))

      private

      # null: only the bootstrap class loader, where every JRuby in the JVM sees it
      def attached?
        java.lang.Class.for_name('allocation_tracing.Hook', false, nil)
        true
      rescue java.lang.ClassNotFoundException
        false
      end

      def attach
        java_home = java.lang.System.get_property('java.home')
        # Process.pid is made up when JRuby runs without native access
        pid = java.lang.ProcessHandle.current.pid.to_s
        builder = java.lang.ProcessBuilder.new(
          File.join(java_home, 'bin', 'java'), '-cp', AGENT, 'allocation_tracing.Attach', pid, AGENT
        )
        # options meant for this JVM, like a debugger port, can stop the child from starting
        %w[JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS].each { |name| builder.environment.remove(name) }
        process = builder.redirect_error_stream(true).start
        output = process.input_stream.to_io.read
        return if process.wait_for == 0 && attached?

        raise Error, "cannot load the Java agent, start JRuby with -J-javaagent:#{AGENT}\n#{output}"
      end
    end
  end
end

module ObjectSpace
  module_function

  def trace_object_allocations
    trace_object_allocations_start
    begin
      yield
    ensure
      trace_object_allocations_stop
    end
  end

  def trace_object_allocations_start
    JRuby::AllocationTracing.tracer.start
    nil
  end

  def trace_object_allocations_stop
    JRuby::AllocationTracing.tracer.stop if JRuby::AllocationTracing.tracer?
    nil
  end

  def trace_object_allocations_clear
    JRuby::AllocationTracing.tracer.clear if JRuby::AllocationTracing.tracer?
    nil
  end

  def allocation_sourcefile(object) = JRuby::AllocationTracing.site(object)&.path

  def allocation_sourceline(object) = JRuby::AllocationTracing.site(object)&.line

  def allocation_generation(object) = JRuby::AllocationTracing.site(object)&.generation

  # JRuby does not know the method an object was allocated in
  def allocation_class_path(_object) = nil

  def allocation_method_id(_object) = nil
end
