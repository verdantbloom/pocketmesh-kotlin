package bar.verdantbloom.mesh.conformance

import bar.verdantbloom.mesh.core.DocumentReader
import bar.verdantbloom.mesh.core.MeshException
import bar.verdantbloom.mesh.core.toGlb
import java.io.File
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    try {
        when {
            args.size == 2 && args[0] == "measure" -> {
                val document = DocumentReader.read(File(args[1]).readText())
                for (o in document.objects) {
                    val m = Conformance.measure(document, o.id) ?: continue
                    println(
                        "${o.label}: ${m.vertices} vertices, ${m.edges} edges, ${m.faces} faces, " +
                            (if (m.closed) "closed, volume ${m.volume} mm3, " else "open, ") + "area ${m.area} mm2" +
                            m.bounds?.let { ", from ${it.min} to ${it.max}" }.orEmpty(),
                    )
                }
            }
            args.size == 3 && args[0] == "export" -> {
                val glb = DocumentReader.read(File(args[1]).readText()).toGlb()
                File(args[2]).writeBytes(glb.bytes)
                glb.issues.forEach(System.err::println)
                println("${glb.triangles} triangles, ${glb.bytes.size} bytes")
            }
            else -> {
                System.err.println("usage: measure <file.pmesh> | export <file.pmesh> <file.glb>")
                exitProcess(2)
            }
        }
    } catch (e: MeshException) {
        System.err.println("${e.code}: ${e.message}")
        exitProcess(1)
    }
}
