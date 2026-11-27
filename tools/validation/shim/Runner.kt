import org.junit.Test
fun main(args: Array<String>) {
    var ok = 0; var bad = 0
    for (cn in args) {
        val c = Class.forName(cn)
        for (m in c.declaredMethods.filter { it.isAnnotationPresent(Test::class.java) }.sortedBy { it.name }) {
            try { m.invoke(c.getDeclaredConstructor().newInstance()); ok++ }
            catch (e: java.lang.reflect.InvocationTargetException) { bad++; println("FAIL ${c.simpleName}.${m.name}: ${e.cause}") }
        }
        println("${c.simpleName}: ok")
    }
    println("--- $ok passed, $bad failed"); if (bad > 0) System.exit(1)
}
