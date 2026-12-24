require 'minitest/autorun'
require 'tmpdir'
require 'action_controller/railtie'
require 'jruby/allocation_tracing'

VIEWS = Dir.mktmpdir
Minitest.after_run { FileUtils.remove_entry(VIEWS) }
Dir.mkdir("#{VIEWS}/sites")
File.write("#{VIEWS}/sites/view.html.erb", "<p>\n<% site = site_of(Object.new) %>\n<%= site %></p>\n")

class TracedApp < Rails::Application
  config.root = VIEWS
  config.eager_load = false
  config.consider_all_requests_local = true
  config.secret_key_base = 'test'
  config.logger = Logger.new(IO::NULL)
  config.hosts.clear
  routes.append do
    get 'action', to: 'sites#action'
    get 'view', to: 'sites#view'
    get 'plain', to: 'sites#plain'
  end
end

class SitesController < ActionController::Base
  prepend_view_path VIEWS
  around_action(only: %i[action view]) { |_, action| ObjectSpace.trace_object_allocations { action.call } }

  helper_method def site_of(object)
    "#{ObjectSpace.allocation_sourcefile(object)}:#{ObjectSpace.allocation_sourceline(object)}"
  end

  LINE = __LINE__ + 2
  def action
    sites = Array.new(20) { site_of(Object.new) }
    render json: sites.uniq
  end

  def plain = render(json: ObjectSpace.allocation_sourceline(Object.new).inspect)
end

TracedApp.initialize!

class TestRails < Minitest::Test
  def get(path)
    status, _, body = TracedApp.call(Rack::MockRequest.env_for(path))
    text = +''
    body.each { |part| text << part }
    body.close if body.respond_to?(:close)
    assert_equal 200, status, text
    text
  end

  def action_site = [["#{__FILE__}:#{SitesController::LINE}"].to_json]

  def test_objects_allocated_in_an_action
    assert_equal action_site, [get('/action')]
  end

  def test_objects_allocated_in_a_view
    assert_includes get('/view'), "sites/view.html.erb:2"
  end

  def test_parallel_requests_trace_until_the_last_one_ends
    bodies = 8.times.map { Thread.new { Array.new(5) { get('/action') } } }.flat_map(&:value)
    assert_equal action_site, bodies.uniq
    assert_equal 'nil', get('/plain')
  end
end
