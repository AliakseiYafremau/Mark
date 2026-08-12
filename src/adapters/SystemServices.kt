package adapters

import application.Clock
import application.IdGenerator
import java.time.Instant
import java.util.UUID

class SystemClock : Clock {
    override fun now(): Instant {
        return Instant.now()
    }
}

class UuidGenerator : IdGenerator {
    override fun newId(): String {
        return UUID.randomUUID().toString()
    }
}
