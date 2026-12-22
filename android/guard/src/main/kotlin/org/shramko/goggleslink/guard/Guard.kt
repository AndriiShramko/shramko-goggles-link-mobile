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
 * Pure Kotlin/JVM: no android.* imports, no UsbManager, no sockets (docs/tasks/aoa-guard.md).
 */
package org.shramko.goggleslink.guard

/** One of the four whole packets this path ever sends. [payload] null: video, checked by size. */
class Template(val cmd: Pair<Int, Int>, val receiver: Int, val flags: Int, val payload: ByteArray?)

/**
 * The whole packets the Virtual Flight path sends (bridge_goggles2.py TEMPLATES): heartbeat 00/00,
 * identity 00/ff, simulator mode 0b/1a, video 0b/53. The Goggles 3 service-mode packet (0x07/0x64) is
 * not among them and never passes the guard.
 */
val TEMPLATES: Map<String, Template> =
    linkedMapOf(
        "heartbeat" to Template(0x00 to 0x00, GOGGLES_0, FLAGS_CONTROL, byteArrayOf(0x00, 0x00, 0x20, 0x00, 0x00, 0x00)),
        "identity" to Template(0x00 to 0xFF, GOGGLES_1, FLAGS_CONTROL, byteArrayOf(0x00)),
        "simulator mode" to Template(0x0B to 0x1A, GOGGLES_0, FLAGS_CONTROL, byteArrayOf(0x01, 0x01, 0x00, 0x00)),
        "video" to Template(0x0B to 0x53, GOGGLES_1, FLAGS_VIDEO, null),
    )

/** Stage 1: a new open, the goggles have not named themselves. Stage 2: exact Goggles 2 / Integra identity. */
val STAGE_TEMPLATES: Map<Int, List<String>> =
    mapOf(1 to listOf("identity"), 2 to listOf("heartbeat", "identity", "simulator mode", "video"))

/** (cmd_set, cmd_id) -> template name, for counting and logs (bridge_goggles2.py ALLOWED). */
val ALLOWED: Map<Pair<Int, Int>, String> = TEMPLATES.entries.associate { (name, t) -> t.cmd to name }

/** The identity codes this path streams to (bridge_goggles2.py MODELS). */
val MODELS: Map<String, String> = mapOf("ZV900" to "DJI Goggles 2", "ZV901" to "DJI Goggles Integra")

/** The video command (bridge_goggles2.py VIDEO). */
val VIDEO_CMD: Pair<Int, Int> = 0x0B to 0x53

/**
 * The name of the TEMPLATES entry this packet matches as a whole, or null. The guard checks the parsed
 * fields - command set, command ID, receiver and payload - not the PC template's raw bytes, and does not
 * pin the sender byte (MOBILE_PROTOCOL.md: the phone route's sender is type 2 / ID 0, the PC route's type
 * 10 / ID 1). Video is checked by size: a 32-byte header then 1 to V2_CHUNK encoded bytes (the PC route's
 * V1 video carries at most V1_CHUNK 978 a packet, the phone route's V2 video at most V2_CHUNK 65 404; the
 * frame cap MAX_FRAME_BYTES is enforced across packets by FrameGuard, not here).
 */
fun templateOf(pkt: Packet): String? {
    for ((name, t) in TEMPLATES) {
        if (pkt.receiver != t.receiver || pkt.cmd != t.cmd) continue
        if (t.payload != null) return if (pkt.payload.contentEquals(t.payload)) name else null
        val size = pkt.payload.size - VIDEO_HEADER
        return if (size in 1..V2_CHUNK) name else null
    }
    return null
}

/** The bytes of a control template (heartbeat, identity, simulator mode) with sequence [seq]. */
fun buildPacket(name: String, seq: Int): ByteArray {
    val t = TEMPLATES[name] ?: throw IllegalArgumentException("unknown template $name")
    val payload = t.payload ?: throw IllegalArgumentException("$name has no fixed payload")
    val body =
        byteArrayOf(
            HOST_ADDR.toByte(),
            t.receiver.toByte(),
            (seq and 0xFF).toByte(),
            ((seq shr 8) and 0xFF).toByte(),
            t.flags.toByte(),
            t.cmd.first.toByte(),
            t.cmd.second.toByte(),
        ) + payload
    return frame(body)
}

/**
 * The accessory identity the phone app accepts (docs/tasks/aoa-guard.md point 4): only manufacturer DJI
 * and model com.dji.logiclink. YMirror and goggles-bridge also accept WM160 and com.dji.link; this guard
 * does not until a review says why. A pure function: the USB layer passes the descriptor's strings in.
 */
fun isDjiAccessory(manufacturer: String, model: String): Boolean =
    manufacturer == "DJI" && model == "com.dji.logiclink"

private fun matchModelCode(text: String?): String? {
    if (text == null) return null
    for (code in listOf("ZV900", "ZV901", "ZV902")) {
        val prefix = "E3T $code"
        if (text.startsWith(prefix)) {
            val rest = text.substring(prefix.length)
            if (rest.isEmpty() || rest[0] == ' ' || rest[0] == '\u0000') return code
        }
    }
    return null
}

/**
 * The one gate every packet passes before the USB layer sends it on the Virtual Flight path. Stage 1
 * (every new open) allows only the identity request; [noteIdentityReply] opens stage 2 after an exact
 * Goggles 2 / Integra identity. [checkOutgoing] refuses anything outside the stage's templates, so no
 * service mode (0x07/0x64), no command scan and no partial packet ever reaches a device.
 */
class Guard {
    /** The guard stage: 1 (identity only) until the goggles name themselves, then 2 (all four templates). */
    var stage: Int = 1
        private set

    private val sentCounts = LinkedHashMap<Pair<Int, Int>, Int>()

    /** Packets written per (cmd_set, cmd_id), for counting and logs. */
    val sent: Map<Pair<Int, Int>, Int> get() = sentCounts

    /**
     * The packets of one write; [ForbiddenPacket] unless every packet is a whole template of the current
     * stage and video is not mixed with control packets in the same write (bridge_goggles2.py
     * check_outgoing). Packets that pass are counted in [sent].
     */
    fun checkOutgoing(data: ByteArray): List<Packet> {
        val allowed = STAGE_TEMPLATES[stage] ?: throw ForbiddenPacket("unknown guard stage $stage")
        val pkts = parsePackets(data)
        for (p in pkts) {
            val name = templateOf(p)
            if (name == null) {
                throw ForbiddenPacket(
                    "refused to send DUML ${p.cmd.first}/${p.cmd.second} to ${p.receiver}, ${p.payload.size} payload bytes: " +
                        "not one of the packets this path sends (${TEMPLATES.keys.joinToString()})",
                )
            }
            if (name !in allowed) {
                throw ForbiddenPacket(
                    "refused to send $name (DUML ${p.cmd.first}/${p.cmd.second}) in guard stage $stage: " +
                        "only ${allowed.joinToString()} goes out at this stage",
                )
            }
        }
        if (pkts.map { it.cmd == VIDEO_CMD }.toSet().size > 1) {
            throw ForbiddenPacket("refused a write that mixes video with control packets")
        }
        for (p in pkts) sentCounts[p.cmd] = (sentCounts[p.cmd] ?: 0) + 1
        return pkts
    }

    /**
     * The goggles named themselves on this open. Only an exact Goggles 2 / Integra identity opens stage 2;
     * a Goggles 3 (ZV902) or any other answer ends the session. Goggles 2 is experimental: stage 2 opens
     * for ZV900 only with the app's own risk-screen consent (contract C1); Integra (ZV901) never needs it.
     */
    fun noteIdentityReply(replyText: String?, consent: Boolean) {
        when (matchModelCode(replyText)) {
            "ZV901" -> stage = 2
            "ZV900" ->
                if (consent) {
                    stage = 2
                } else {
                    throw ConsentRefused(
                        "the identity says DJI Goggles 2 (experimental): stage 2 opens only with the app's risk-box consent",
                    )
                }
            "ZV902" ->
                throw Goggles3Answered("the device answered E3T ZV902 (DJI Goggles 3): not for this Virtual Flight path")
            else ->
                throw IdentityRefused(
                    "the identity reply names no DJI Goggles 2 / Integra model: the session ends, nothing more is sent",
                )
        }
    }
}