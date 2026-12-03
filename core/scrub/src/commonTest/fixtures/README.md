# Scrubber test fixtures

Every file here was made by a tool, never by hand, so a test's expected answer comes from something other than
the scrubber's own reading of a format. Where no installed tool writes a structure, a short script assembles it and
a tool then reads it back before it is trusted (said in its row). The build turns the folder, folders included,
into a generated Kotlin source (`Fixtures.bytes("jpeg/comment.jpg")`), so the same files reach the JVM host tests
and the iOS simulator tests.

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

### `jpeg/` — JPEG cleaning

Each starts from `photo.jpg` unless said otherwise; "exiftool …" means `exiftool -overwrite_original …` on a copy.

| File | Made with |
|---|---|
| `exif-gps.jpg` | exiftool `-GPSLatitude=51.5007 -GPSLatitudeRef=N -GPSLongitude=0.1246 -GPSLongitudeRef=W -GPSAltitude=11` |
| `exif-camera.jpg` | exiftool `-Make=Canon "-Model=Canon EOS R5" "-LensModel=RF24-105mm F4 L IS USM"` |
| `exif-date.jpg` | exiftool `"-DateTimeOriginal=2026:05:04 10:11:12" -OffsetTimeOriginal=+01:00` |
| `exif-software.jpg` | exiftool `"-Software=Photo Editor 3.1"` |
| `exif-owner.jpg` | exiftool `-SerialNumber=012345678901 "-OwnerName=Jane Example"` |
| `exif-settings.jpg` | exiftool `-FNumber=2.8 -ExposureTime=1/250 -ISO=200` |
| `exif-thumbnail.jpg` | exiftool `"-ThumbnailImage<=thumb.jpg"`, the thumbnail made by `sips -z 16 16 photo.jpg` |
| `exif-all.jpg` | exiftool with the GPS, camera, date, software and owner tags above and `-Orientation#=6` |
| `orientation-0.jpg`, `-1`, `-3`, `-6`, `-8`, `-9` | exiftool `-Orientation#=N` (1 also `-Make=Canon`; 0 and 9 are out of range) |
| `exif-thumbnail-software.jpg` | `exif-thumbnail.jpg`, then exiftool `"-IFD1:Software=Photo Editor 3.1"` (a tag in the thumbnail's IFD) |
| `exif-storage.jpg` | exiftool writing every storage-only tag it will: sizes, bits, compression, photometric, samples, planar, resolution, white point, chromaticities, YCbCr fields, reference black/white, ExifVersion, FlashpixVersion, ComponentsConfiguration, ColorSpace, InteropIndex |
| `orientation-6-intel.jpg` | exiftool `-EXIF:all=`, then `-ExifByteOrder=Little-endian -Orientation#=6` |
| `xmp.jpg` | exiftool `-XMP-exif:GPSLatitude=… -XMP-exif:GPSLongitude=… -XMP-tiff:Make=Canon -XMP-xmp:CreateDate=… -XMP-xmp:CreatorTool=… -XMP-aux:SerialNumber=…` |
| `xmp-extended.jpg` | exiftool `-XMP-dc:Description=` with an 80,000-character caption; exiftool splits it into extended XMP |
| `iptc.jpg` | exiftool `-IPTC:By-line=… -IPTC:City=London -IPTC:DateCreated=… -IPTC:OriginatingProgram=… -IPTC:Caption-Abstract=…` |
| `comment.jpg` | exiftool `"-Comment=Taken at the bridge"` |
| `icc-two-part.jpg` | exiftool `"-ICC_Profile<=big.icc"`: macOS's `sRGB Profile.icc` with one 70,000-byte private tag added (a script; tag offsets moved, profile ID zeroed), too big for one segment, so exiftool writes two |
| `cmyk.jpg` | `sips -m "Generic CMYK Profile.icc" photo.jpg` (a CMYK JPEG with Adobe's APP14), then exiftool `-ICC_Profile=` to keep it small |
| `stuffed.jpg` | `sips -s format jpeg` from ffmpeg's `geq=random(1)*255:random(2)*255:random(3)*255` noise: its image data holds stuffed 0xFF bytes |
| `progressive.jpg` | `jpegtran -progressive -copy all photo.jpg`, then exiftool `-GPSLatitude=51.5007 -GPSLatitudeRef=N` |
| `mpf.jpg` | a script: an APP2 MPF index after JFIF, then the 16×16 thumbnail appended as the second image it points at; exiftool reads both entries and `-b -MPImage2` extracts the appended JPEG |
| `jfif-thumbnail.jpg` | a script: the JFIF header replaced by one carrying a 2×1 RGB thumbnail; exiftool reads it back |
| `trailer.jpg` | `cat photo.jpg thumb.jpg`: data after the image's end that nothing declares |
| `tags/<group>-<tag>.jpg` | exiftool writing that one tag (`-IFD0:`, `-ExifIFD:`, `-GPS:`, `-IPTC:` or `-XMP-…:`), with `-api Compact=NoPadding` |

A new fixture gets a row here saying how it was made. Keep files small; the whole folder is compiled into the tests.
