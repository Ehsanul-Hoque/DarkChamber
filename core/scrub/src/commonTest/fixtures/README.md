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

### `png/` — PNG cleaning

Each starts from `photo.png` unless said otherwise; "exiftool …" means `exiftool -overwrite_original …` on a copy.

| File | Made with |
|---|---|
| `text-<Tag>.png` | exiftool `-PNG:<Tag>=…`, one text chunk each: Title, Author, Description, Copyright, CreationTime, Software, Disclaimer, Warning (`-PNG:PNGWarning`), Source, Comment, and the keywords exiftool adds: Artist, Make, Model, CreateDate (`create-date`), ModDate (`modify-date`), TimeStamp |
| `text-unknown.png` | a script: a `tEXt` chunk with the keyword `Location`, which the PNG specification does not define; exiftool reads it back |
| `ztxt-Author.png` | exiftool `-z -PNG:Author=…` with text long enough to compress (`zTXt`) |
| `itxt-Author.png`, `itxt-z-Author.png` | exiftool `-PNG:Author=…` with a character outside Latin-1 (`iTXt`); the second long and with `-z` (compressed `iTXt`) |
| `time.png` | exiftool `"-PNG:ModifyDate=…"` (`tIME`) |
| `xmp.png` | exiftool with the same XMP fields as `jpeg/xmp.jpg` (`iTXt`, keyword `XML:com.adobe.xmp`) |
| `exif-gps.png` | exiftool `-GPSLatitude=… -GPSLatitudeRef=N -GPSLongitude=… -GPSLongitudeRef=W` (`eXIf`) |
| `exif-all.png` | exiftool with GPS, `-EXIF:Make`, `-EXIF:Model`, `-EXIF:DateTimeOriginal`, `-EXIF:Software`, `-EXIF:SerialNumber` and `-Orientation#=6` |
| `orientation-1.png`, `-3`, `-6`, `-8` | exiftool `-Orientation#=N` (1 also `-EXIF:Make=Canon`) |
| `orientation-6-intel.png` | exiftool `-ExifByteOrder=Little-endian -Orientation#=6` |
| `exif-prefixed.png` | a script: an `eXIf` whose data starts with `Exif` and two NULs, as some writers wrongly do, orientation 6; exiftool reads it back (warning of the header) |
| `sips.png` | `sips -s format png photo.jpg` (macOS): `sRGB`, an `eXIf` of storage tags, an XMP packet |
| `icc.png` | exiftool `"-ICC_Profile<=sRGB Profile.icc"` (`iCCP`) |
| `hdr.png` | `ffmpeg -vf setparams=color_primaries=bt2020:color_trc=smpte2084:colorspace=bt2020nc` (`cICP`, `cHRM`) |
| `keep-all.png` | a script: `gAMA`, `sBIT`, `bKGD`, `tRNS`, `mDCV` and `cLLI` with valid contents for 8-bit RGB before `IDAT`; exiftool validates it and sips decodes it |
| `palette.png` | `ffmpeg -pix_fmt pal8` (`PLTE`) |
| `animated.png` | `ffmpeg -f lavfi -i testsrc=size=16x16:rate=5 -t 0.6 -plays 0 -f apng` (`acTL`, `fcTL`, `fdAT`) |
| `private.png` | a script: a private chunk `prVt` before `IDAT`; exiftool validates it and sips decodes it |
| `trailer.png` | `cat photo.png photo.jpg`: data after `IEND` |

### `heic/` — HEIF cleaning

Each starts from `photo.heic` (whose picture carries an `irot` property) unless said otherwise; "exiftool …" means
`exiftool -overwrite_original …` on a copy. exiftool stores Exif as an `Exif` item and XMP as a `mime` item
(`application/rdf+xml`), both in `mdat`, located by an `iloc` of version 0.

| File | Made with |
|---|---|
| `exif-gps.heic`, `exif-camera.heic`, `exif-date.heic`, `exif-software.heic`, `exif-owner.heic`, `exif-settings.heic` | exiftool with the same tags as the `jpeg/` file of that name |
| `orientation-3.heic`, `orientation-6.heic` | exiftool `-Orientation#=N`: an Exif item of exactly the orientation-only block the scrubber writes |
| `exif-all.heic` | exiftool with GPS, camera, date, software, serial and owner tags and `-Orientation#=6` |
| `xmp.heic` | exiftool with the same XMP fields as `jpeg/xmp.jpg` |
| `exif-xmp.heic` | exiftool `-GPSLatitude=… -GPSLatitudeRef=N -XMP-tiff:Make=Canon`: an Exif item and an XMP item |
| `rotated.heic` | exiftool `-Rotation=90 -GPSLatitude=… -GPSLatitudeRef=N`: the turn in `irot`, beside an Exif item |
| `sips-gps.heic` | `sips -s format heic jpeg/exif-gps.jpg` (macOS) |
| `iloc-idat.heic` | a script: `exif-gps.heic` with its Exif data moved into an `idat` box, `iloc` version 1, construction method 1 |
| `iloc-idat-wide.heic` | the same as `iloc-idat.heic` with 8-byte offsets and lengths |
| `iloc-extents.heic` | a script: `exif-gps.heic` with its Exif item described as two extents |
| `iloc-wide.heic` | a script: `exif-gps.heic` with `iloc` version 2 — 32-bit item ids and count, 8-byte offsets and lengths, 4-byte base offsets |
| `iloc-index.heic` | a script: `exif-gps.heic` with `iloc` version 1 and 4-byte extent indexes; exiftool reads it, ImageIO decodes no file with extent indexes |
| `items-wide.heic` | a script: `exif-xmp.heic` with 32-bit item ids throughout — `iinf` version 1, every `infe` version 3, `iloc` version 2 |
| `xmp-named.heic` | a script: `xmp.heic` with its XMP item named by 200 `x` characters in its `infe` |

`heic/refused/` holds files the scrubber must refuse:

| File | Made with |
|---|---|
| `refused/iloc-two-byte.heic` | a script: `exif-gps.heic` with an `iloc` of 2-byte offsets and lengths, laid out consistently; the format allows only 0, 4 or 8 bytes, and neither exiftool ("No Extents for Exif item") nor ImageIO reads it |
| `refused/iloc-two-byte-index.heic` | a script: the same for 2-byte extent indexes (`iloc` version 1); ImageIO does not decode it |

The other scripted files are read back by exiftool (`-validate` OK, the same GPS tags) and, all but `iloc-index.heic`,
decoded by sips.

### `movie/` — movie cleaning

"exiftool …" means `exiftool -overwrite_original …` on a copy of `clip.mp4` (or `clip.mov`, `audio.m4a` where said);
exiftool moves `moov` before `mdat`. Every ffmpeg file has `-bitexact` and its `moov` after `mdat`. `clip.mp4` already
carries ffmpeg's encoder tag (an encoder item in `moov/udta/meta/ilst`).

| File | Made with |
|---|---|
| `keys.mp4` | exiftool `-Keys:GPSCoordinates -Keys:Make -Keys:Model -Keys:Software -Keys:CreationDate`: a QuickTime-form `moov/meta` (handler `mdta`) with a key list, as an iPhone writes |
| `userdata.mp4` | exiftool `-UserData:GPSCoordinates -UserData:Make -UserData:Model -UserData:DateTimeOriginal`: atoms in `moov/udta` |
| `itemlist.mp4` | exiftool `-ItemList:Artist -ItemList:ContentCreateDate`: items in `moov/udta/meta/ilst` |
| `audio-tags.m4a` | exiftool on `audio.m4a`: `-ItemList:Title -ItemList:Artist -ItemList:ContentCreateDate` |
| `xmp.mp4` | exiftool `-XMP-exif:GPSLatitude -XMP-exif:GPSLongitude -XMP-tiff:Make`: XMP in a top-level `uuid` box |
| `xmp.mov` | exiftool on `clip.mov`: `-XMP-exif:GPSLatitude -XMP-tiff:Make`: XMP in a `udta/XMP_` atom |
| `xmp-big.mp4` | exiftool `-XMP-dc:Description=` 70,000 `x` characters: an XMP box larger than the 64 KiB copy buffer |
| `all.mov` | exiftool on `clip.mov`: keys, user data and XMP together |
| `tags/keys-<Tag>.mp4`, `tags/userdata-<Tag>.mp4`, `tags/itemlist-<Tag>.mp4` | exiftool `-Keys:<Tag>=…` / `-UserData:<Tag>=…` / `-ItemList:<Tag>=…`, one tag per file |
| `times.mp4` | ffmpeg `-metadata creation_time=2026-05-04T10:11:12Z`: the time in `mvhd`, `tkhd` and `mdhd` |
| `times-v1.mp4` | a script: `times.mp4` with those three headers rewritten as version 1 (64-bit times and durations) |
| `rotated.mp4` | `ffmpeg -display_rotation 90 -i times.mp4 -c copy`: a quarter turn in the track's matrix |
| `faststart.mp4` | ffmpeg with `creation_time`, `location` and `-movflags +faststart` (`moov` first) |
| `location.mov` | ffmpeg `-metadata location=… -f mov`: a `©xyz` atom |
| `co64.mov` | a script: `location.mov` with `stco` rewritten as `co64` (64-bit chunk offsets) |
| `udta-large.mp4` | a script: `clip.mp4` with its `udta` given a 64-bit size |
| `udta-terminator.mov` | a script: `clip.mov` with a 32-bit zero ending its `udta`, as older QuickTime writers did |
| `uuid-xmp-moov.mp4` | a script: `clip.mp4` with an XMP `uuid` box inside `moov` |
| `tracks.mov` | ffmpeg, picture and sound, `-metadata:s:a title=Voice -f mov`: a track with its own `udta` |
| `fragmented.mp4` | ffmpeg `-movflags frag_keyframe+empty_moov`: `moof`/`mdat` pairs after an empty `moov` |

`movie/refused/` holds files the scrubber must refuse:

| File | Made with |
|---|---|
| `refused/timecode.mov` | ffmpeg `-timecode 10:11:12:00 -f mov`: a timecode track (handler and sample entry `tmcd`) |
| `refused/timed-meta.mp4` | a script: ffmpeg's picture-and-sound MP4 with the sound track's handler set to `meta` |
| `refused/timed-<type>.mp4` | a script: the same file with the sound track's sample entry renamed `gpmd`, `camm`, `mebx`, `metx`, `mett` or `urim`, one per file |
| `refused/uuid-moov.mp4`, `refused/uuid-trak.mp4`, `refused/uuid-top.mp4` | a script: `clip.mp4` with a `uuid` box of the extended type a Canon raw file keeps its maker notes under, inside `moov`, inside the track, or at the end of the file |

Scripts only reshape `moov` in files whose `moov` comes last, so no sample moves. Every file decodes with ffmpeg and
exiftool reads it (`-validate` OK, but `uuid-moov.mp4`, whose box exiftool tries to read as Canon's).

A new fixture gets a row here saying how it was made. Keep files small; the whole folder is compiled into the tests.
