/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 Andrii Shramko and the Shramko Goggles Link mobile contributors.
 *
 * The Virtual Flight guard, ported from the main project's orchestrator/bridge_goggles2.py
 * (Shramko Goggles Link, AGPL-3.0-or-later): the four-packet allowlist (TEMPLATES), the two stages
 * (STAGE_TEMPLATES), the identity gate and the Goggles 2 consent (contract C1), and the accessory
 * identity check. The open Android apps for Integra and Goggles 2 (YMirror, goggles-bridge) send
 * whatever their code builds; this guard is the allowlist the phone app (#12) may only send through.
 * The main project's duml.py / bridge_goggles2.py were ported from grom-labs/toolya (AGPL-3.0); the
 * credit chain is in the repository NOTICE. Written from the protocol description, not copied code.
 *
 * Where the phone differs from the PC program, and why ([Route.PHONE]):
 *  - its sender is 2/0 and not 10/1: that is the phone's address in goggles-bridge's MOBILE_PROTOCOL.md;
 *  - its video is DUML V2 and not V1: that is what DJI's own phone app sends.
 * Everything else is the original's rule; [Route.PC] is the original unchanged, to compare the two.
 *
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets (docs/tasks/aoa-guard.md).
 */
package org.shramko.goggleslink.guard

import java.util.Collections

/** Who sends. Each route has one sender address and one form of the video packet, and never the other's. */
enum class Route(val sender: Int, val v2Video: Boolean) {
    /** The PC program: byte for byte the rules of bridge_goggles2.py. The phone never sends this way. */
    PC(HOST_ADDR, false),

    /** The phone as the goggles' USB accessory. */
    PHONE(APP_ADDR, true),
}

/** One of the four whole packets this path ever sends. [payload] null: video, checked by size. */
class Template internal constructor(
    val cmd: Pair<Int, Int>,
    val receiver: Int,
    val flags: Int,
    payload: ByteArray?,
) {
    private val bytes = payload

    /** A copy: a caller that changes it does not change what may go out. */
    val payload: ByteArray? get() = bytes?.copyOf()
}

/** The identity request (bridge_goggles2.py IDENTITY) and the video command (VIDEO). */
val IDENTITY_CMD: Pair<Int, Int> = 0x00 to 0xFF
val VIDEO_CMD: Pair<Int, Int> = 0x0B to 0x53

/**
 * The whole packets the Virtual Flight path sends (bridge_goggles2.py TEMPLATES): heartbeat 00/00,
 * identity 00/ff, simulator mode 0b/1a, video 0b/53. The Goggles 3 service-mode packet (0x07/0x64) is
 * not among them and never passes the guard. Nobody can add to this table or change it at run time.
 */
val TEMPLATES: Map<String, Template> = Collections.unmodifiableMap(
    linkedMapOf(
        "heartbeat" to Template(0x00 to 0x00, GOGGLES_0, FLAGS_CONTROL, byteArrayOf(0x00, 0x00, 0x20, 0x00, 0x00, 0x00)),
        "identity" to Template(IDENTITY_CMD, GOGGLES_1, FLAGS_CONTROL, byteArrayOf(0x00)),
        "simulator mode" to Template(0x0B to 0x1A, GOGGLES_0, FLAGS_CONTROL, byteArrayOf(0x01, 0x01, 0x00, 0x00)),
        "video" to Template(VIDEO_CMD, GOGGLES_1, FLAGS_VIDEO, null),
    ),
)

/** Stage 1: a new open, the goggles have not named themselves. Stage 2: exact Goggles 2 / Integra identity. */
val STAGE_TEMPLATES: Map<Int, List<String>> = Collections.unmodifiableMap(
    mapOf(
        1 to Collections.unmodifiableList(listOf("identity")),
        2 to Collections.unmodifiableList(listOf("heartbeat", "identity", "simulator mode", "video")),
    ),
)

/** (cmd_set, cmd_id) -> template name, for counting and logs (bridge_goggles2.py ALLOWED). */
val ALLOWED: Map<Pair<Int, Int>, String> = TEMPLATES.entries.associate { (name, t) -> t.cmd to name }

/** The response bit of the flags byte (bridge_goggles2.py RESPONSE_BIT). */
const val RESPONSE_BIT = 0x80

/**
 * The name of the TEMPLATES entry this packet matches as a whole on [route], or null: sender, receiver, flags,
 * command and payload together (bridge_goggles2.py template_of). Video is checked by size: a 32-byte header, then
 * 1 to V1_CHUNK (PC) or V2_CHUNK (phone) encoded bytes; how large a whole picture may be is FrameGuard's part.
 */
fun templateOf(pkt: Packet, route: Route): String? {
    for ((name, t) in TEMPLATES) {
        if (pkt.sender != route.sender || pkt.receiver != t.receiver || pkt.flags != t.flags || pkt.cmd != t.cmd) continue
        val fixed = t.payload
        if (fixed != null) return if (!pkt.v2 && pkt.payload.contentEquals(fixed)) name else null
        val most = if (route.v2Video) V2_CHUNK else V1_CHUNK
        return if (pkt.v2 == route.v2Video && pkt.payload.size - VIDEO_HEADER in 1..most) name else null
    }
    return null
}

/** The bytes of a control template (heartbeat, identity, simulator mode) of [route] with sequence [seq]. */
fun buildPacket(name: String, seq: Int, route: Route): ByteArray {
    val t = TEMPLATES[name] ?: throw IllegalArgumentException("unknown template $name")
    val payload = t.payload ?: throw IllegalArgumentException("$name has no fixed payload")
    return makePkt(t.receiver, t.cmd.first, t.cmd.second, payload, t.flags, seq, route.sender)
}

/**
 * The accessory identity the phone app accepts (docs/tasks/aoa-guard.md point 4): only manufacturer DJI
 * and model com.dji.logiclink. YMirror and goggles-bridge also accept WM160 and com.dji.link; this guard
 * does not until a review says why. A pure function: the USB layer passes the descriptor's strings in.
 */
fun isDjiAccessory(manufacturer: String, model: String): Boolean =
    manufacturer == "DJI" && model == "com.dji.logiclink"

/** The code after "E3T " at the start of an identity text, when a space, a NUL or the end follows it. */
private fun matchModelCode(text: String): String? {
    for (code in listOf("ZV900", "ZV901", "ZV902")) {
        val prefix = "E3T $code"
        if (text.startsWith(prefix)) {
            val rest = text.substring(prefix.length)
            if (rest.isEmpty() || rest[0] == ' ' || rest[0] == '\u0000') return code
        }
    }
    return null
}

/** True when the text names one model of the family and no second one (device_profiles.py code_of). */
private fun namesOneModel(text: String): Boolean {
    val shown = text.substringBefore('\u0000').take(80).lowercase()
    return listOf("zv900", "zv901", "zv902", "zv300").count { it in shown } == 1
}

/**
 * The one gate every packet of one connection passes before the USB layer sends it on the Virtual Flight path.
 * Stage 1 (every new connection, so every new Guard) allows only the identity request; stage 2 opens by the
 * goggles' own answer to that request, given to [received] as the bytes that were read, never by a text of the
 * caller. [checkOutgoing] refuses anything outside the stage's templates, so no service mode (0x07/0x64), no
 * command scan and no partial packet ever reaches a device. A refusal is final: from then on nothing passes.
 *
 * [consent]: contract C1, the app's own risk screen for Goggles 2 was confirmed. Never true by default.
 */
class Guard(private val route: Route, private val consent: Boolean = false) {
    /** The guard stage: 1 (identity only) until the goggles name themselves, then 2 (all four templates). */
    @get:Synchronized
    var stage: Int = 1
        private set

    private var ended: Refused? = null
    private var asked: Int? = null // the sequence of the identity request that is not answered yet
    private var heard = ByteArray(0)
    private val sentCounts = LinkedHashMap<Pair<Int, Int>, Int>()

    /** Packets that passed per (cmd_set, cmd_id), for counting and logs. */
    val sent: Map<Pair<Int, Int>, Int> @Synchronized get() = LinkedHashMap(sentCounts)

    /**
     * The packets of one write; [ForbiddenPacket] unless every packet is a whole template of the current
     * stage and video is not mixed with control packets in the same write (bridge_goggles2.py
     * check_outgoing). Packets that pass are counted in [sent]. This says yes or no and hands out no bytes:
     * what goes to the wire comes from [FrameGuard.write], which calls this.
     */
    @Synchronized
    fun checkOutgoing(data: ByteArray): List<Packet> {
        ended?.let { throw it }
        val allowed = STAGE_TEMPLATES[stage] ?: throw ForbiddenPacket("unknown guard stage $stage")
        val pkts = parsePackets(data)
        for (p in pkts) {
            val name = templateOf(p, route)
            if (name == null) {
                throw ForbiddenPacket(
                    "refused to send DUML %02x/%02x from %02x to %02x, flags %02x, %d payload bytes: not one of the packets this path sends (%s)"
                        .format(p.cmd.first, p.cmd.second, p.sender, p.receiver, p.flags, p.payload.size, TEMPLATES.keys.joinToString()),
                )
            }
            if (name !in allowed) {
                throw ForbiddenPacket(
                    "refused to send $name (DUML %02x/%02x) in guard stage $stage: only ${allowed.joinToString()} goes out at this stage"
                        .format(p.cmd.first, p.cmd.second),
                )
            }
        }
        if (pkts.map { it.cmd == VIDEO_CMD }.toSet().size > 1) {
            throw ForbiddenPacket("refused a write that mixes video with control packets")
        }
        for (p in pkts) {
            sentCounts[p.cmd] = (sentCounts[p.cmd] ?: 0) + 1
            if (p.cmd == IDENTITY_CMD) asked = p.seq
        }
        return pkts
    }

    /**
     * Bytes read from the goggles, in the order they came; a packet may be cut between two reads. Returns the whole
     * packets in them. The answer to our identity request is judged here: an exact Integra (ZV901) opens stage 2,
     * Goggles 2 (ZV900) only with [consent]; a Goggles 3 (ZV902) or any other model raises [Refused].
     */
    @Synchronized
    fun received(data: ByteArray): List<Packet> {
        ended?.let { throw it }
        heard += data
        val (found, end) = incomingPackets(heard)
        // the rest may be the start of a packet, and no packet is longer than V1_PACKET
        heard = heard.copyOfRange(maxOf(end, heard.size - V1_PACKET), heard.size)
        for (p in found) {
            if (isIdentityReply(p)) {
                asked = null
                judge(String(p.payload, 1, p.payload.size - 1, Charsets.ISO_8859_1))
            }
        }
        return found
    }

    /** bridge_goggles2.py match_identity: the goggles' answer to this very request, to us, with status 00. */
    private fun isIdentityReply(p: Packet): Boolean =
        p.cmd == IDENTITY_CMD && p.flags and RESPONSE_BIT != 0 && p.sender == GOGGLES_1 &&
            p.receiver == route.sender && p.seq == asked && p.payload.isNotEmpty() && p.payload[0] == 0.toByte()

    private fun judge(text: String) {
        when (matchModelCode(text)) {
            "ZV901" -> stage = 2
            "ZV900" ->
                if (consent) {
                    stage = 2
                } else {
                    refuse(
                        ConsentRefused(
                            "the identity says DJI Goggles 2 (experimental): stage 2 opens only with the app's risk-box consent",
                        ),
                    )
                }
            "ZV902" ->
                if (namesOneModel(text)) {
                    refuse(Goggles3Answered("the device answered E3T ZV902 (DJI Goggles 3): not for this Virtual Flight path"))
                } else {
                    refuse(IdentityRefused("the identity reply names two models: the session ends, nothing more is sent"))
                }
            else ->
                refuse(
                    IdentityRefused(
                        "the identity reply names no DJI Goggles 2 / Integra model: the session ends, nothing more is sent",
                    ),
                )
        }
    }

    private fun refuse(why: Refused): Nothing {
        stage = 1
        ended = why
        throw why
    }
}
