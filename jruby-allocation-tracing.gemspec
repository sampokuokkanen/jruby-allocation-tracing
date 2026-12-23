jars = %w[agent tracer].map { |name| "lib/jruby/allocation_tracing/#{name}.jar" }
missing = jars.reject { |jar| File.exist?(File.join(__dir__, jar)) }
raise "run build.sh first, missing: #{missing.join(', ')}" unless missing.empty?

Gem::Specification.new do |s|
  s.name = 'jruby-allocation-tracing'
  s.version = '0.0.1'
  s.platform = 'java'
  s.summary = 'ObjectSpace.trace_object_allocations for JRuby'
  s.description = 'Records the file and line where objects are allocated, with a Java agent that is only active while ' \
                  'tracing. Works on JRuby 10 without changes to JRuby.'
  s.license = 'MIT'
  s.homepage = 'https://github.com/sampokuokkanen/jruby-allocation-tracing'
  s.authors = ['Sampo Kuokkanen']
  s.files = Dir['lib/**/*.{rb,jar}', 'ext/**/*.java', 'build.sh', 'README.md', 'CHANGELOG.md', 'LICENSE.txt']
  s.metadata = {
    'source_code_uri' => s.homepage,
    'changelog_uri' => "#{s.homepage}/blob/main/CHANGELOG.md",
    'rubygems_mfa_required' => 'true',
    # not on rubygems.org yet; remove this to push there
    'allowed_push_host' => 'https://not-released.invalid'
  }
  s.required_ruby_version = '>= 3.4'
end
