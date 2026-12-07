# IntegerVideoVault-Android

V2 stores each imported media item as **one positive integer**, persisted as its decimal numeral. The source file is removed from the import cache after encoding.

The reversible V2 container is:
MAGIC | original byte length | exact original bytes | SHA-256.

Playback decodes the integer to a temporary file and uses AndroidX Media3 PlayerView, providing VLC-like play/pause, seeking, timeline and standard playback controls.

The A/B/interleaving mathematical scheme discussed with the user is intentionally the next codec layer; V2 is an exact working baseline and does not pretend that unresolved A/B rules are already formalized.

A reversible integer is a representation, not automatic compression: arbitrary incompressible video still contains essentially the same information.


## Storage pipeline
Imports are streamed directly from the Android content provider in 1 MiB chunks. Each chunk is independently represented as a positive integer decimal file, so the entire MP4 is never loaded into RAM. Import and reconstruction report their current stage and byte progress; reconstructed media is written to internal temporary storage and verified with SHA-256 before playback/export.
