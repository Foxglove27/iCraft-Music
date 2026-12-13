/**
 * The AAC decoder of JAAD 0.8.7 ({@code de.sfuhrm:jaad}, <https://github.com/DV8FromTheWorld/JAADec>, originally by
 * in-somnia, <https://jaadec.sourceforge.net/>), public domain, see THIRD_PARTY.md. Only the {@code aac} part is
 * copied; MP4 files are read by iCraft's own {@code Mp4File}.
 *
 * <p>Changed for iCraft: the package name (so it can never clash with another mod that bundles JAAD), and two fixes
 * in {@code syntax/ICStream}, each marked "iCraft fix": the random numbers of perceptual noise substitution (PNS),
 * which came out as silence, and the inverse quantisation of the largest allowed value 8191, which threw.
 * Leave the rest as vendored code.
 */
package net.foxglove.icraft.client.audio.decode.jaad;
