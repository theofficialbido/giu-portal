package app.giuportal.parser

object Fixtures {
    fun read(path: String): String =
        requireNotNull(javaClass.classLoader.getResource("fixtures/$path")) { "missing fixture $path" }.readText()
}
