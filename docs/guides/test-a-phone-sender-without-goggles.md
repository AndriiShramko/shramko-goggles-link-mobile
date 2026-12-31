# Test a phone sender without goggles

The Android app will one day send the phone's screen to DJI Goggles 3 over a USB cable. Before
anything touches the goggles, the sender can be tested against `tools/fake_receiver.py` on your PC:
the PC plays the receiver's side, the phone sends to it over the cable, and the PC says PASS or
FAIL for what arrived. No goggles, no root, no DJI software.

## What you need

- A Windows PC with Python 3.9 or newer and `ffmpeg`/`ffprobe` installed (the checks use your own
  ffprobe; without it those two checks print SKIP and the rest still runs).
- An Android phone with USB debugging enabled (Settings → Developer options → USB debugging).
- The USB cable, and [adb](https://developer.android.com/tools/adb) (Google platform-tools) on the PC.

## Steps

1. Connect the phone to the PC with the cable and accept the debugging prompt on the phone.
   Check that adb sees it:

   ```
   adb devices
   ```

   The phone's serial number should be listed. If it says `unauthorized`, accept the prompt on the
   phone and run the command again.

2. Tell the phone to send anything addressed to its own port 42420 to the PC's port 42420:

   ```
   adb reverse tcp:42420 tcp:42420
   ```

   (No output means it worked. If the cable is unplugged, run it again.)

3. Start the fake receiver in this repository's folder:

   ```
   python tools\fake_receiver.py
   ```

   It prints `fake_receiver: listening on 127.0.0.1:42420 — waiting for the sender` and waits.
   It only listens on 127.0.0.1 — nothing outside your own PC can reach it.

4. Start the phone sender (the app's "send to the PC" action, once it exists; until then any
   program on the phone that sends the Eyepiece protocol to `127.0.0.1:42420` works — the phone's
   `127.0.0.1` is the PC's because of step 2).

5. Watch the PC. When the sender finishes (or after `--frames N` pictures), the receiver prints
   one line per check:

   ```
   PASS STREAM sent first
   PASS STREAM is 1920x1080 h264
   PASS at least one picture arrived
   PASS keyframe flag == IDR
   PASS every picture starts with an AUD, keyframes carry SPS
   PASS no B-frames
   PASS one reference frame
   Received 30 pictures (1 keyframes, 123456 bytes); saved to fake-receiver.h264
   ```

   Anything else than PASS means the sender needs a fix — the line names what is wrong. The exit
   code is 0 when everything passed, 1 otherwise, so a script can use it.

6. The recording is saved to `fake-receiver.h264` (or wherever `--out` points). It is a plain
   H.264 file: play it, or check it rule by rule with the companion tool:

   ```
   python tools\check_h264.py fake-receiver.h264
   ```

## What the checks mean, in plain words

- **STREAM sent first** — the sender must announce the picture size and codec before any video,
  like the real receiver needs.
- **STREAM is 1920x1080 h264** — the announcement says exactly 1920x1080 H.264; the goggles'
  panel has no scaler.
- **at least one picture arrived** — the sender connected and really sent video. When it did not, the
  checks below print SKIP and the run is a FAIL: nothing was tested.
- **keyframe flag == IDR** — the sender's "this is a keyframe" marker matches the actual picture
  content; the real receiver uses it to resynchronise.
- **every picture starts with an AUD, keyframes carry SPS** — each picture is delimited the way
  the decoder expects, and every keyframe carries the decoder setup (SPS/PPS).
- **no B-frames / one reference frame** — the stream has no B-frames and a single reference frame,
  so the decoder never waits and falls behind.

## If something goes wrong

- `fake_receiver: listening...` never appears — the port is taken (another copy is running, or
  something else uses 42420). Start it on another port with `--port 42421` and use
  `adb reverse tcp:42421 tcp:42421` on the phone side... the phone sender must then also target
  that port.
- The receiver waits forever — the phone sender never connected. Check `adb devices`, redo
  step 2, and make sure the sender on the phone targets `127.0.0.1:42420`.
- A check FAILs — the saved `fake-receiver.h264` is exactly what the phone sent; open it with
  `python tools\check_h264.py fake-receiver.h264` to see which encoder rule the stream breaks.