/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The guard's typed errors, ported from the main project's orchestrator/bridge_goggles2.py
 * (Shramko Goggles Link, AGPL-3.0-or-later): BridgeError and its subclasses ForbiddenPacket,
 * FrameTooLarge, Refused, IdentityRefused, Goggles3Answered, DeviceRefused and ConsentRefused; SessionRefused and
 * SessionLost stand for what the PC program's session raises on the same two occasions. Each ported file
 * keeps a line of credit to the main project; the full credit chain is in the repository NOTICE.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets (docs/tasks/aoa-guard.md).
 */
package org.shramko.goggleslink.guard

/** The guard had to stop or refused a packet; the message is what the app shows the user. */
open class GuardError(message: String) : RuntimeException(message)

/** A write held a DUML packet this path never sends, or not yet, or bytes that are not whole valid packets. */
class ForbiddenPacket(message: String) : GuardError(message)

/** A frame over [MAX_FRAME_BYTES] could not be dropped whole, or such frames kept coming. */
class FrameTooLarge(message: String) : GuardError(message)

/** The run stops, nothing more is sent, and every later connection of the run is refused (not retried). */
open class Refused(message: String) : GuardError(message)

/** The other end of the cable is not DJI's Virtual Flight accessory: refused before the first packet. */
class DeviceRefused(message: String) : Refused(message)

/** The goggles answered one of our requests with something else than "done" (for example d6 to simulator mode). */
class SessionRefused(message: String) : Refused(message)

/** This connection is over: pulled, closed, or the goggles stopped answering. A new one starts from the beginning. */
class SessionLost(message: String) : GuardError(message)

/** The device named another model, or gave no valid identity reply. */
open class IdentityRefused(message: String) : Refused(message)

/**
 * The device answered "E3T ZV902" (DJI Goggles 3): not for this Virtual Flight path, which ends as for any
 * other model. The app may hand it over to the Goggles 3 path, which asks it again.
 */
class Goggles3Answered(message: String) : IdentityRefused(message)

/**
 * Contract C1: the identity says DJI Goggles 2 and the session carries no risk-box consent. Nothing but the
 * identity request was sent. [code] lets the app open the risk box.
 */
class ConsentRefused(message: String) : Refused(message) {
    /** The stable code the app matches to open its own risk screen (bridge_goggles2.py ConsentRefused.code). */
    val code: String = CODE

    companion object {
        const val CODE = "goggles2_needs_consent"
    }
}
