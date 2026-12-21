package legend.core.audio.opus;

import legend.core.MathHelper;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Ogg Page as defined by <a href="https://datatracker.ietf.org/doc/html/rfc3533#section-6">RFC3533</a>
 * <table>
 *  <tr><th></th><th style="text-align: center">0</th><th></th><th style="text-align: center">1</th><th></th><th style="text-align: center">2</th><th></th><th style="text-align: center">3</th></tr>
 *  <tr><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td></tr>
 *  <tr><td style="text-align: center">|</td><td style="text-align: center">O</td><td style="text-align: center">|</td><td style="text-align: center">g</td><td style="text-align: center">|</td><td style="text-align: center">g</td><td style="text-align: center">|</td><td style="text-align: center">S</td><td style="text-align: center">|</td></tr>
 *  <tr><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td></tr>
 *  <tr><td style="text-align: center">|</td><td style="text-align: center">{@link OggPage#VERSION}</td><td style="text-align: center">|</td><td style="text-align: center">{@link OggPage#headerTypeFlag}</td><td style="text-align: center">|</td><td colspan=3></td><td style="text-align: center">|</td></tr>
 *  <tr><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td></td><td></td><td></td><td style="text-align: center">+</td></tr>
 *  <tr><td style="text-align: center">|</td><td style="text-align: center" colspan=7>{@link OggPage#granulePosition}</td><td style="text-align: center">|</td></tr>
 *  <tr><td style="text-align: center">+</td><td></td><td></td><td></td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td></tr>
 *  <tr><td style="text-align: center">|</td><td colspan=3></td><td style="text-align: center">|</td><td style="text-align: center" colspan=3>{@link OggPage#bitstreamSerialNumber}</td><td style="text-align: center">:</td></tr>
 *  <tr><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------<td style="text-align: center">+</td></tr>
 *  <tr><td style="text-align: center">:</td><td colspan=3></td><td style="text-align: center">|</td><td style="text-align: center" colspan=3>{@link OggPage#pageSequenceNumber}</td><td style="text-align: center">:</td></tr>
 *  <tr><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td></tr>
 *  <tr><td style="text-align: center">:</td><td colspan=3></td><td style="text-align: center">|</td><td style="text-align: center" colspan=3>CRC Checksum</td><td style="text-align: center">:</td></tr>
 *  <tr><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td></tr>
 *  <tr><td style="text-align: center">:</td><td colspan=3></td><td style="text-align: center">|</td><td style="text-align: center">Segment Table Length</td><td style="text-align: center">|</td><td style="text-align: center">{@link OggPage#segmentTable}</td><td style="text-align: center">:</td></tr>
 *  <tr><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td><td style="text-align: center">---------------------</td><td style="text-align: center">+</td></tr>
 *  <tr><td style="text-align: center">:</td><td style="text-align: center" colspan=7></td><td style="text-align: center">:</td></tr>
 * </table>
 */
final class OggPage {
  private final static byte[] MAGIC_SIGNATURE = {'O', 'g', 'g', 'S'};
  private final static byte VERSION = 0;
  /**
   * 0x1 Continued packet (data didn't fit into previous one)
   * 0x2 Start of logical stream BoS
   * 0x4 End of logical stream EoS
   */
  private static final int MAX_LACING_SEGMENTS = 255;
  private byte headerTypeFlag;
  private final long initialGranulePosition;
  private long granulePosition;
  private final int bitstreamSerialNumber;
  private final int pageSequenceNumber;
  private final List<byte[]> segmentTable = new ArrayList<>();
  private final List<Integer> granuleDeltas = new ArrayList<>();
  private int lacingSegmentCount;
  private final int segmentLimit;


  OggPage(final byte headerTypeFlag, final long granulePosition, final int bitstreamSerialNumber, final int pageSequenceNumber, final int segmentLimit) {
    this.headerTypeFlag = headerTypeFlag;
    this.initialGranulePosition = granulePosition;
    this.granulePosition = granulePosition;
    this.bitstreamSerialNumber = bitstreamSerialNumber;
    this.pageSequenceNumber = pageSequenceNumber;
    this.segmentLimit = Math.clamp(segmentLimit, 1, MAX_LACING_SEGMENTS);
  }

  boolean isEmpty() {
    return this.segmentTable.isEmpty();
  }

  boolean isFull() {
    return this.lacingSegmentCount >= this.segmentLimit;
  }

  boolean canFit(final int dataLength) {
    return this.lacingSegmentCount + countLacingSegments(dataLength) <= this.segmentLimit;
  }

  void addDataSegment(final byte[] data) {
    this.segmentTable.add(data);
    this.granuleDeltas.add(0);
    this.lacingSegmentCount += countLacingSegments(data.length);
  }

  void addAudioSegment(final byte[] opusPacket) {
    this.granulePosition += 960;

    this.segmentTable.add(opusPacket);
    this.granuleDeltas.add(960);
    this.lacingSegmentCount += countLacingSegments(opusPacket.length);
  }

  long getGranulePosition() {
    return this.granulePosition;
  }

  void setEndOfStream() {
    this.headerTypeFlag |= 0x4;
  }

  byte[] toBytes() {
    final ByteArrayOutputStream bos = new ByteArrayOutputStream();
    this.writeTo(bos, this.pageSequenceNumber, (this.headerTypeFlag & 0x04) != 0);
    return bos.toByteArray();
  }

  /**
   * Serializes this page without mutating its fields, splitting across RFC 3533
   * continuation pages whenever the lacing table would exceed 255 entries.
   *
   * @return the next page sequence number after all emitted pages
   */
  int writeTo(final ByteArrayOutputStream out, final int startingSequenceNumber, final boolean markEndOfStream) {
    final boolean endOfStream = markEndOfStream || (this.headerTypeFlag & 0x04) != 0;
    int sequenceNumber = startingSequenceNumber;

    if(this.segmentTable.isEmpty()) {
      final byte flags = (byte)((this.headerTypeFlag & 0x03) | (endOfStream ? 0x04 : 0));
      this.emitPage(out, flags, this.granulePosition, sequenceNumber, new byte[0], new byte[0]);
      return sequenceNumber + 1;
    }

    final ByteArrayOutputStream lacing = new ByteArrayOutputStream(MAX_LACING_SEGMENTS);
    final ByteArrayOutputStream payload = new ByteArrayOutputStream();
    int pagesEmitted = 0;
    boolean pageContinued = (this.headerTypeFlag & 0x01) != 0;
    boolean completedPacketOnPage = false;
    long currentGranule = this.initialGranulePosition;
    long pageGranule = -1L;

    for(int i = 0; i < this.segmentTable.size(); i++) {
      final byte[] segment = this.segmentTable.get(i);
      final int granuleDelta = this.granuleDeltas.get(i);
      int offset = 0;
      int remaining = segment.length;

      while(remaining >= 255) {
        lacing.write(0xff);
        payload.write(segment, offset, 255);
        offset += 255;
        remaining -= 255;

        if(lacing.size() == MAX_LACING_SEGMENTS) {
          final byte flags = (byte)((pageContinued ? 0x01 : 0) | (pagesEmitted == 0 ? (this.headerTypeFlag & 0x02) : 0));
          this.emitPage(out, flags, completedPacketOnPage ? pageGranule : -1L, sequenceNumber++, lacing.toByteArray(), payload.toByteArray());
          pagesEmitted++;
          lacing.reset();
          payload.reset();
          pageContinued = true;
          completedPacketOnPage = false;
          pageGranule = -1L;
        }
      }

      lacing.write(remaining);
      if(remaining > 0) {
        payload.write(segment, offset, remaining);
      }

      currentGranule += granuleDelta;
      completedPacketOnPage = true;
      pageGranule = currentGranule;

      if(lacing.size() == MAX_LACING_SEGMENTS && i < this.segmentTable.size() - 1) {
        final byte flags = (byte)((pageContinued ? 0x01 : 0) | (pagesEmitted == 0 ? (this.headerTypeFlag & 0x02) : 0));
        this.emitPage(out, flags, pageGranule, sequenceNumber++, lacing.toByteArray(), payload.toByteArray());
        pagesEmitted++;
        lacing.reset();
        payload.reset();
        pageContinued = false;
        completedPacketOnPage = false;
        pageGranule = -1L;
      }
    }

    if(lacing.size() > 0) {
      final byte flags = (byte)((pageContinued ? 0x01 : 0)
        | (pagesEmitted == 0 ? (this.headerTypeFlag & 0x02) : 0)
        | (endOfStream ? 0x04 : 0));
      this.emitPage(out, flags, completedPacketOnPage ? pageGranule : -1L, sequenceNumber++, lacing.toByteArray(), payload.toByteArray());
    }

    return sequenceNumber;
  }

  private void emitPage(final ByteArrayOutputStream out, final byte flags, final long granulePos, final int sequenceNumber, final byte[] lacing, final byte[] payload) {
    final ByteArrayOutputStream bos = new ByteArrayOutputStream(27 + lacing.length + payload.length);

    bos.writeBytes(MAGIC_SIGNATURE);
    bos.write(VERSION);
    bos.write(flags);
    bos.writeBytes(long2Bytes(granulePos));
    bos.writeBytes(int2Bytes(this.bitstreamSerialNumber));
    bos.writeBytes(int2Bytes(sequenceNumber));
    bos.writeBytes(new byte[4]);

    bos.write(lacing.length);
    bos.writeBytes(lacing);
    bos.writeBytes(payload);

    final byte[] data = bos.toByteArray();
    MathHelper.setInt(data, 0x16, getCrc(data));
    out.writeBytes(data);
  }

  static int countLacingSegments(final int length) {
    return (length / 255) + 1;
  }

  private static byte[] int2Bytes(final int value) {
    final byte[] output = new byte[4];

    output[0] = (byte)value;
    output[1] = (byte)(value >>> 8);
    output[2] = (byte)(value >>> 16);
    output[3] = (byte)(value >>> 24);

    return output;
  }

  private static byte[] long2Bytes(final long value) {
    final byte[] output = new byte[8];

    output[0] = (byte)value;
    output[1] = (byte)(value >>> 8);
    output[2] = (byte)(value >>> 16);
    output[3] = (byte)(value >>> 24);
    output[4] = (byte)(value >>> 32);
    output[5] = (byte)(value >>> 40);
    output[6] = (byte)(value >>> 48);
    output[7] = (byte)(value >>> 56);

    return output;
  }

  private static final int CRC_POLYNOMIAL = 0x4c11db7;
  private static final int[] CRC_TABLE = new int[256];
  static {
    int crc;
    for (int i = 0; i < 256; i++) {
      crc = i << 24;
      for (int j = 0; j < 8; j++) {
        if ((crc & 0x80000000) != 0) {
          crc = ((crc << 1) ^ CRC_POLYNOMIAL);
        } else {
          crc <<= 1;
        }
      }
      CRC_TABLE[i] = crc;
    }
  }

  private static int getCrc(final byte[] data) {
    int crc = 0;
    int x = 0;
    int y = 0;

    for(final byte b : data) {
      x = crc << 8;
      y = CRC_TABLE[(((crc >>> 24) & 0xff) ^ (b & 0xff))];
      crc = x ^ y;
    }

    return crc;
  }
}
