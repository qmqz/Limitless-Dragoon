package legend.core.audio.opus;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class OpusFile {
  private final List<OggPage> pages = new ArrayList<>();
  private final int serialNumber;
  private final OpusTags opusTags = new OpusTags();

  public OpusFile(final byte channelCount, final short preSkip, final int originalSampleRate) {
    final Random random = new Random();
    this.serialNumber = random.nextInt();

    final OggPage headerPage = new OggPage((byte)0x02, 0, this.serialNumber, 0, 50);
    final OpusHead opusHead = new OpusHead(channelCount, preSkip, originalSampleRate, 0);
    headerPage.addDataSegment(opusHead.toBytes());

    this.pages.add(headerPage);

    final OggPage commentsPage = new OggPage((byte) 0x00, 0, this.serialNumber, 1, 50);

    this.pages.add(commentsPage);

    this.pages.add(new OggPage((byte)0x0, 0, this.serialNumber, 2, 50));
  }

  public void addOpusSegment(final byte[] data) {
    final OggPage last = this.pages.getLast();
    if(last.isFull() || (!last.isEmpty() && !last.canFit(data.length))) {
      this.pages.add(new OggPage((byte)0x0, last.getGranulePosition(), this.serialNumber, this.pages.size(), 50));
    }

    this.pages.getLast().addAudioSegment(data);
  }

  public void addComment(final String comment) {
    this.opusTags.addComment(comment);
  }

  public byte[] toBytes() {
    final ByteArrayOutputStream bos = new ByteArrayOutputStream();
    final OggPage commentsPage = new OggPage((byte)0x00, 0, this.serialNumber, 1, 255);
    commentsPage.addDataSegment(this.opusTags.toBytes());

    int sequenceNumber = 0;
    for(int i = 0; i < this.pages.size(); i++) {
      final OggPage page = i == 1 ? commentsPage : this.pages.get(i);
      final boolean isLast = i == this.pages.size() - 1;
      sequenceNumber = page.writeTo(bos, sequenceNumber, isLast);
    }

    return bos.toByteArray();
  }
}
