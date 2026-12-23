require 'minitest/autorun'
require 'open3'
require 'rbconfig'
require 'socket'
require 'jruby/allocation_tracing'

class TestAllocationTracing < Minitest::Test
  LIB = File.expand_path('../lib', __dir__)

  def line(object) = ObjectSpace.allocation_sourceline(object)

  def jruby(*options, script, env: {})
    Open3.capture3(env, RbConfig.ruby, *options, "-I#{LIB}", '-rjruby/allocation_tracing', '-e', script)
  end

  def test_records_the_allocation_site
    ObjectSpace.trace_object_allocations do
      objects = [Object.new, 'a'.dup, [1], { a: 1 }]; here = __LINE__
      objects.each do |o|
        assert_equal [__FILE__, here], [ObjectSpace.allocation_sourcefile(o), line(o)]
        assert_kind_of Integer, ObjectSpace.allocation_generation(o)
      end
    end
  end

  def test_nesting_and_extra_stop
    ObjectSpace.trace_object_allocations_start
    ObjectSpace.trace_object_allocations { }
    assert line(Object.new)
    2.times { ObjectSpace.trace_object_allocations_stop }
    assert_nil line(Object.new)
    ObjectSpace.trace_object_allocations { assert line(Object.new) }
  end

  def test_stops_when_the_block_raises
    assert_raises(RuntimeError) { ObjectSpace.trace_object_allocations { raise 'x' } }
    assert_nil line(Object.new)
  end

  def test_keeps_sites_after_stop_until_clear
    o = ObjectSpace.trace_object_allocations { Object.new }
    assert line(o)
    ObjectSpace.trace_object_allocations_clear
    assert_nil line(o)
  end

  def test_threads
    ObjectSpace.trace_object_allocations do
      objects = 4.times.map { Thread.new { Array.new(500) { Object.new } } }.flat_map(&:value)
      assert(objects.all? { |o| line(o) })
    end
  end

  def allocate_and_drop = 5000.times { Object.new }

  def test_does_not_keep_objects_alive
    tracer = JRuby::AllocationTracing.tracer
    ObjectSpace.trace_object_allocations do
      allocate_and_drop
      40.times do
        break if tracer.size < 1000
        java.lang.System.gc
        sleep 0.05
        Object.new
      end
      assert_operator tracer.size, :<, 1000
    end
  end

  def test_startup_agent_prints_nothing
    out, err, = jruby("-J-javaagent:#{JRuby::AllocationTracing::AGENT}",
                      'ObjectSpace.trace_object_allocations { p ObjectSpace.allocation_sourceline(Object.new) }')
    assert_equal ["1\n", ''], [out, err]
  end

  def test_attaches_without_native_access
    out, err, = jruby('-Xnative.enabled=false',
                      'ObjectSpace.trace_object_allocations { p ObjectSpace.allocation_sourceline(Object.new) }')
    assert_equal "1\n", out, err
  end

  def test_child_jvm_ignores_options_meant_for_this_one
    port = TCPServer.open('127.0.0.1', 0) { |s| s.addr[1] }
    options = "-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:#{port}"
    out, err, = jruby('ObjectSpace.trace_object_allocations { p ObjectSpace.allocation_sourceline(Object.new) }',
                      env: { 'JAVA_TOOL_OPTIONS' => options })
    assert_equal '1', out.lines.last&.chomp, err
  end

  def test_raises_when_nothing_was_patched
    JRuby::AllocationTracing.tracer
    target = java.util.ArrayList.java_class
    patch = Java::Allocation_tracingJruby::ConstructorPatch.new(target)
    2.times do
      e = assert_raises(java.lang.IllegalStateException) { Java::Allocation_tracing::Hook.start(target, patch, nil) }
      assert_match(/no constructor of java.util.ArrayList was patched/, e.message)
    end
  end

  def test_explains_what_to_do_when_attaching_is_disabled
    out, = jruby('-J-XX:+DisableAttachMechanism',
                 'begin; ObjectSpace.trace_object_allocations_start; rescue => e; puts e.message; end')
    assert_match(/start JRuby with -J-javaagent:/, out)
  end
end
