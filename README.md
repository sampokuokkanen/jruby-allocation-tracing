# jruby-allocation-tracing

`ObjectSpace.trace_object_allocations` for JRuby, without changes to JRuby.

## Install

It is not on rubygems.org yet. The jars are not in Git, so build the gem from a clone:

    $ ./build.sh path/to/jruby.jar
    $ jruby -S gem build jruby-allocation-tracing.gemspec
    $ jruby -S gem install --local jruby-allocation-tracing-*.gem

Build with the `jruby.jar` of JRuby 10.0. The gem then works on 10.0 and 10.1.

## Use

    $ jruby -rjruby/allocation_tracing app.rb

```ruby
ObjectSpace.trace_object_allocations do
  o = Object.new
  ObjectSpace.allocation_sourcefile(o) # => "app.rb"
  ObjectSpace.allocation_sourceline(o) # => 2
end
```

It also provides what `RUBY_DEBUG_KEEP_ALLOC_SITE=true` needs in ruby/debug. That takes a ruby/debug that runs on JRuby;
released versions (1.11) need a C extension.

### Rails

Trace the actions you are interested in:

```ruby
require 'jruby/allocation_tracing'

class PostsController < ApplicationController
  around_action { |_, action| ObjectSpace.trace_object_allocations { action.call } }
end
```

Then ask for the site of an object, in the action or in a view. Objects that a gem creates for you have a site inside
that gem. That includes Active Record objects, even from `Post.new`.

While one request is traced, so are all other threads of the process, and they slow down too. Use it in development,
not in production.

## How it works

A Java agent patches the constructors of `org.jruby.RubyBasicObject` when tracing starts and restores them when it
stops. The agent is loaded the first time tracing starts, by a child JVM that attaches to this one. The JVM prints
warnings about that. To avoid them, or where attaching is not allowed, load the agent at startup:

    $ jruby -J-javaagent:path/to/lib/jruby/allocation_tracing/agent.jar -rjruby/allocation_tracing app.rb

## Limits

* Needs JRuby 10 and Java 21 or newer.
* Tracing is slow: about 8 to 10 µs for each object, mostly for finding the caller. No cost was measurable after it stops.
* `allocation_class_path` and `allocation_method_id` are always nil.
* Integers, Floats and other objects JRuby creates without a runtime are not recorded.
* It uses JRuby internals, so a new JRuby release can break it.

## Development

    $ ./build.sh path/to/jruby.jar
    $ jruby -Ilib test/test_allocation_tracing.rb
    $ BUNDLE_GEMFILE=test/rails/Gemfile bundle install
    $ BUNDLE_GEMFILE=test/rails/Gemfile bundle exec jruby -Ilib test/rails/test_rails.rb
    $ java -XX:+EnableDynamicAgentLoading -Djruby.home=path/to/jruby test/Loaders.java path/to/jruby.jar lib

## License

MIT, see [LICENSE.txt](LICENSE.txt).
