class Calc
  def initialize(base) = @base = base

  def add(x)
    @base + x
  end
end

calc = Calc.new(10)
puts calc.add(5)
