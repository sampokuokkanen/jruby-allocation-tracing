jars = %w[agent tracer].map { |name| "lib/jruby/allocation_tracing/#{name}.jar" }
missing = jars.reject { |jar| File.exist?(File.join(__dir__, jar)) }
raise "run build.sh first, missing: #{missing.join(', ')}" unless missing.empty?

Gem::Specification.new do |s|
  s.name = 'jruby-allocation-tracing'
  s.version = '0.0.1'
  s.platform = 'java'
  s.summary = 'ObjectSpace.trace_object_allocations for JRuby'
  s.authors = ['Sampo Kuokkanen']
  s.files = Dir['lib/**/*.{rb,jar}', 'ext/**/*.java', 'build.sh', 'README.md']
  s.required_ruby_version = '>= 3.4'
end
