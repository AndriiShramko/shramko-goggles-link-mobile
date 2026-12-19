/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The guard's typed errors, ported from the main project's orchestrator/bridge_goggles2.py
 * (Shramko Goggles Link, AGPL-3.0-or-later): BridgeError and its subclasses ForbiddenPacket,
 * FrameTooLarge, Refused, IdentityRefused, Goggles3Answered and ConsentRefused. Each ported file
 * keeps a line of credit to the main project; the full credit chain is in the repository NOTICE.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets (docs/tasks/aoa-guard.md).
 */
package org.shramko.goggleslink.guard

/** The guard had to stop or refused a packet; the message is what the app shows the user. */
open class GuardError(message: String) : RuntimeException(message)

/** A write held a DUML command this path never sends, or bytes that are not whole valid V1 packets. */
class ForbiddenPacket(message: String) : GuardError(message)

/** A frame over [MAX_FRAME_BYTES] could not be dropped whole, or such frames kept coming. */
class FrameTooLarge(message: String) : GuardError(message)

/** The run stops, nothing more is sent, and every later open is refused (not retried). */
open class Refused(message: String) : GuardError(message)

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