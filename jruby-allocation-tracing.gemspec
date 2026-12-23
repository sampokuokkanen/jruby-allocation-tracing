Gem::Specification.new do |s|
  s.name = 'jruby-allocation-tracing'
  s.version = '0.0.1'
  s.platform = 'java'
  s.summary = 'ObjectSpace.trace_object_allocations for JRuby'
  s.authors = ['Sampo Kuokkanen']
  s.files = Dir['lib/**/*.{rb,jar}', 'ext/**/*.java']
  s.required_ruby_version = '>= 3.4'
end
