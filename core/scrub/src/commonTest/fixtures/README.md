# Scrubber test fixtures

Every file here was made by a tool, never by hand, so a test's expected answer comes from something other than
the scrubber's own reading of a format. The build turns the folder into a generated Kotlin source
(`Fixtures.bytes("name")`), so the same files reach the JVM host tests and the iOS simulator tests.

| File | Made with |
|---|---|
| `photo.png` | `ffmpeg -f lavfi -i "color=c=red:s=64x64,drawbox=x=0:y=0:w=32:h=64:color=blue:t=fill" -frames:v 1` |
| `photo.jpg`, `photo.heic` | `sips -s format jpeg` / `sips -s format heic` from `photo.png` (macOS) |
| `photo.avif` | `ffmpeg -i photo.png -c:v libsvtav1 -frames:v 1` |
| `png-named.jpg` | a copy of `photo.png` under a JPEG name: format is read from the bytes, never the name |
| `clip.mp4` | `ffmpeg -f lavfi -i testsrc=size=64x64:rate=10 -t 0.2 -c:v libx264 -pix_fmt yuv420p` |
| `clip-iso5.mp4`, `clip-avc1.mp4` | the same with `-brand iso5` / `-brand avc1` (major brands outside the usual list) |
| `clip.mov`, `clip.3gp` | the same with `-f mov` / `-f 3gp` |
| `old-qt.mov` | `clip.mov` with its `ftyp` box renamed `free` at the same size — a QuickTime file with no `ftyp`, as older cameras wrote; it still decodes with every sample where `stco` says |
| `audio.m4a` | `ffmpeg -f lavfi -i sine=frequency=440:duration=0.1 -c:a aac` |

A new fixture gets a row here saying how it was made. Keep files small; the whole folder is compiled into the tests.
