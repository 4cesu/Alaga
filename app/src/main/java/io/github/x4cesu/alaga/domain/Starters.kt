package io.github.x4cesu.alaga.domain

enum class Kind(val label: String, val moves: Boolean = false) {
    CAR("Car", true), MOTORCYCLE("Motorcycle", true), BICYCLE("Bicycle", true), HOME("Home"), APPLIANCE("Appliance"), OTHER("Other")
}

/** An example to start from. The owner's manual always knows better. */
data class Starter(val name: String, val rule: Rule, val warnDays: Int = 7)

private fun months(count: Int, distance: Int = 0) = Rule(count, Period.MONTH, distance)
private fun yearly(name: String) = Starter(name, Rule(1, Period.YEAR, fixed = true), 30)

private val STARTERS = mapOf(
    Kind.CAR to listOf(
        Starter("Oil change", months(6, 5_000)), Starter("Tire rotation", months(6, 10_000)), yearly("Registration"), yearly("Insurance"),
        Starter("Brake check", months(12, 20_000)), Starter("Battery check", months(6)), Starter("Coolant", months(24, 40_000)), Starter("Car wash", Rule(2, Period.WEEK), 0),
    ),
    Kind.MOTORCYCLE to listOf(
        Starter("Oil change", months(3, 2_000)), Starter("Chain cleaning", months(1, 500), 3), yearly("Registration"), yearly("Insurance"),
        Starter("Brake check", months(6, 5_000)), Starter("Spark plug", months(12, 8_000)), Starter("Tire pressure", Rule(2, Period.WEEK), 0),
    ),
    Kind.BICYCLE to listOf(
        Starter("Chain cleaning", months(1), 3), Starter("Tire pressure", Rule(1, Period.WEEK), 0), Starter("Brake check", months(3)), Starter("Full tune-up", months(12), 14),
    ),
    Kind.HOME to listOf(
        Starter("Termite check", months(12), 14), Starter("Water tank cleaning", months(6), 14), Starter("Roof and gutters", months(6), 14), Starter("Septic tank", Rule(3, Period.YEAR), 30),
        Starter("Fire extinguisher", months(12), 30), Starter("Smoke alarm battery", months(6)), Starter("LPG hose check", months(6)), yearly("Property tax"),
    ),
    Kind.APPLIANCE to listOf(
        Starter("Aircon filter", Rule(2, Period.WEEK), 1), Starter("Aircon cleaning", months(6), 14), Starter("Water filter cartridge", months(6), 14),
        Starter("Refrigerator coils", months(6)), Starter("Washing machine drum", months(1), 3), Starter("Fan cleaning", months(1), 3),
    ),
)

fun startersFor(kind: Kind): List<Starter> = STARTERS[kind].orEmpty()
