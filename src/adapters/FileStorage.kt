package adapters

import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.nio.file.Files
import java.nio.file.Path

class ObjectFileStore(private val baseDirectory: Path) {
    fun <T> load(fileName: String, defaultValue: T): T {
        val file = baseDirectory.resolve(fileName)
        if (!Files.exists(file)) {
            return defaultValue
        }

        ObjectInputStream(Files.newInputStream(file)).use { input ->
            @Suppress("UNCHECKED_CAST")
            return input.readObject() as T
        }
    }

    fun save(fileName: String, value: Any) {
        Files.createDirectories(baseDirectory)
        val file = baseDirectory.resolve(fileName)
        ObjectOutputStream(Files.newOutputStream(file)).use { output ->
            output.writeObject(value)
        }
    }
}
