package legend.game.android;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/**
 * Downloads the HD art zips and writes their entries straight to files, so the
 * zips themselves never take up space. The entries are stored uncompressed: a
 * place in the zip is a place in a file, and a download can go on from any byte.
 *
 * Works in {@code <filesDir>/hd-art}: "state" says which zip and which entry is
 * next, "current" is the entry being written. The art is unpacked there too and
 * moved to {@code <filesDir>/Dragoon4K} once complete, so that an unfinished
 * download never hides art the player put elsewhere. No Android imports, so it
 * can be tested on a PC.
 */
public final class HdArtDownload {
  public static final String FOLDER = "Dragoon4K";

  /** One zip. It counts as unpacked when its last entry exists with the right size. */
  public record Part(String name, long size, String lastEntry, long lastSize) { }

  /** The base address, then the zips in download order. */
  public record Source(String base, List<Part> parts) {
    public static Source parse(final String text) {
      final String[] lines = text.trim().split("\\s*\n\\s*");
      final List<Part> parts = new ArrayList<>();
      for(int i = 1; i < lines.length; i++) {
        final String[] f = lines[i].split("\\|");
        parts.add(new Part(f[0], Long.parseLong(f[1]), f[2], Long.parseLong(f[3])));
      }
      return new Source(lines[0], parts);
    }

    public long total() {
      long total = 0;
      for(final Part part : this.parts) {
        total += part.size;
      }
      return total;
    }

    /** Whether the parent of a Dragoon4K folder holds every zip's files. */
    public boolean installedIn(final File root) {
      for(final Part part : this.parts) {
        if(!unpacked(root, part)) {
          return false;
        }
      }
      return true;
    }
  }

  public enum Result { DONE, PAUSED, NO_CONNECTION, NOT_AVAILABLE, DAMAGED, NO_SPACE }

  private static final int SIG_ENTRY = 0x504b0304;
  private static final int SIG_DIRECTORY = 0x504b0102;
  private static final int HEADER = 30;

  /** Seconds between tries. Running out of these without any progress gives up. */
  private final int[] waits;
  private final Source source;
  private final File filesDir;
  private final File work;
  private final File state;
  private final File current;
  private final File root;

  private volatile boolean paused;
  private volatile boolean waiting;
  private volatile long done;
  private volatile IOException error;
  private volatile HttpURLConnection connection;

  public HdArtDownload(final Source source, final File filesDir) {
    this(source, filesDir, 2, 5, 10, 20, 30, 60, 60, 60);
  }

  HdArtDownload(final Source source, final File filesDir, final int... waits) {
    this.source = source;
    this.filesDir = filesDir;
    this.waits = waits;
    this.work = new File(filesDir, "hd-art");
    this.state = new File(this.work, "state");
    this.current = new File(this.work, "current");
    // A folder that is already in use gets the missing files directly
    this.root = new File(filesDir, FOLDER).isDirectory() ? filesDir : this.work;
    this.done = this.measure();
  }

  /** Bytes downloaded so far, out of {@link Source#total()}. */
  public long done() {
    return this.done;
  }

  /** Whether the connection dropped and the next try is pending. */
  public boolean waiting() {
    return this.waiting;
  }

  /** The latest problem, for the log. */
  public IOException error() {
    return this.error;
  }

  public boolean pausing() {
    return this.paused;
  }

  /** Any thread: makes {@link #run()} return soon. Nothing already written is lost. */
  public void pause() {
    synchronized(this) {
      this.paused = true;
      this.notifyAll();
    }
    final HttpURLConnection open = this.connection;
    if(open != null) {
      // Closing a connection is network work, which Android forbids on the UI thread
      new Thread(open::disconnect, "hd-art-pause").start();
    }
  }

  /** Downloads whatever is missing. Blocks until done, paused or out of tries. */
  public Result run() {
    int tries = 0;
    int damaged = 0;
    long best = this.done;

    while(!this.paused) {
      try {
        for(final Part part : this.source.parts) {
          if(!unpacked(this.root, part)) {
            this.fetch(part);
          }
        }
        this.finish();
        return Result.DONE;
      } catch(final Stop e) {
        this.error = e;
        return e.result;
      } catch(final Damaged e) {
        this.error = e;
        if(++damaged == 3) {
          return Result.DAMAGED;
        }
      } catch(final IOException e) {
        // Most likely a dropped connection
        this.error = e;
      }

      this.done = this.measure();
      if(this.done > best) {
        best = this.done;
        tries = 0;
      }
      if(tries == this.waits.length) {
        return this.paused ? Result.PAUSED : Result.NO_CONNECTION;
      }
      this.sleep(this.waits[tries++]);
    }
    return Result.PAUSED;
  }

  private synchronized void sleep(final int seconds) {
    this.waiting = true;
    final long end = System.nanoTime() + seconds * 1_000_000_000L;
    try {
      long left;
      while(!this.paused && (left = (end - System.nanoTime()) / 1_000_000) > 0) {
        this.wait(left);
      }
    } catch(final InterruptedException e) {
      this.paused = true;
    }
    this.waiting = false;
  }

  private static boolean unpacked(final File root, final Part part) {
    final File last = new File(root, part.lastEntry);
    return last.isFile() && last.length() == part.lastSize;
  }

  private long measure() {
    long sum = 0;
    boolean first = true;
    for(final Part part : this.source.parts) {
      if(unpacked(this.root, part)) {
        sum += part.size;
      } else if(first) {
        first = false;
        final long offset = this.savedOffset(part);
        if(offset >= 0) {
          sum += offset + this.current.length();
        }
      }
    }
    return sum;
  }

  // ------------------------------------------------------------------
  // One zip
  // ------------------------------------------------------------------

  private void fetch(final Part part) throws IOException {
    long offset = this.savedOffset(part);
    if(offset < 0) {
      this.delete(this.current);
      offset = 0;
      this.save(part, offset);
    }

    final long before = this.measure() - offset - this.current.length();
    // Only the first entry can have been started or finished by an earlier run
    boolean resumed = true;
    InputStream in = this.open(part, offset);
    try {
      while(true) {
        final Entry entry = this.readHeader(in, part, offset);
        if(entry == null) {
          // The end, yet the last file isn't the listed one: not the zip we expect
          throw new Stop(Result.NOT_AVAILABLE);
        }

        final long next = entry.data + entry.size;
        final File target = new File(this.root, entry.name);
        if(entry.name.endsWith("/")) {
          this.makeDir(target);
        } else {
          final CRC32 crc = new CRC32();
          long have = 0;
          if(resumed) {
            if(!this.current.isFile() && target.isFile() && target.length() == entry.size && this.checksum(target, crc) == entry.size && crc.getValue() == entry.crc) {
              have = -1;
            } else {
              crc.reset();
              have = this.current.isFile() ? this.checksum(this.current, crc) : 0;
              if(have > entry.size) {
                this.delete(this.current);
                crc.reset();
                have = 0;
              }
            }
          }

          if(have != 0) {
            this.close(in);
            in = null;
            in = this.open(part, have < 0 ? next : entry.data + have);
          }
          if(have >= 0) {
            this.write(in, entry, have, crc, before);
            this.makeDir(target.getParentFile());
            this.move(this.current, target);
          }
        }

        resumed = false;
        offset = next;
        this.save(part, offset);
        this.done = before + offset;
        if(unpacked(this.root, part)) {
          return;
        }
      }
    } finally {
      this.close(in);
    }
  }

  /** @param data where the entry's bytes start in the zip */
  private record Entry(String name, long size, long crc, long data) { }

  private Entry readHeader(final InputStream in, final Part part, final long offset) throws IOException {
    final DataInputStream data = new DataInputStream(in);
    final int signature = data.readInt();
    if(signature == SIG_DIRECTORY) {
      return null;
    }
    if(signature != SIG_ENTRY) {
      this.delete(this.state);
      throw new Damaged();
    }

    final byte[] fixed = new byte[HEADER - 4];
    data.readFully(fixed);
    final byte[] name = new byte[u16(fixed, 22)];
    data.readFully(name);
    data.readFully(new byte[u16(fixed, 24)]);

    final Entry entry = new Entry(new String(name, StandardCharsets.UTF_8), u32(fixed, 18), u32(fixed, 10),
      offset + HEADER + name.length + u16(fixed, 24));
    final boolean plain = (u16(fixed, 2) & 9) == 0 && u16(fixed, 4) == 0 && u32(fixed, 14) == entry.size;
    final boolean safe = entry.name.startsWith(FOLDER + '/') && !entry.name.contains("..") && entry.name.indexOf('\\') < 0 && entry.name.indexOf('\0') < 0;
    if(!plain || !safe || entry.data + entry.size >= part.size) {
      throw new Stop(Result.NOT_AVAILABLE);
    }
    return entry;
  }

  private void write(final InputStream in, final Entry entry, final long have, final CRC32 crc, final long before) throws IOException {
    long at = have;
    try(final FileOutputStream out = this.append(have > 0)) {
      final byte[] buffer = new byte[256 * 1024];
      while(at < entry.size) {
        final int read = in.read(buffer, 0, (int)Math.min(buffer.length, entry.size - at));
        if(read < 0 || this.paused) {
          throw new EOFException();
        }
        try {
          out.write(buffer, 0, read);
        } catch(final IOException e) {
          throw new Stop(Result.NO_SPACE);
        }
        crc.update(buffer, 0, read);
        at += read;
        this.done = before + entry.data + at;
      }
      this.sync(out);
    }

    if(crc.getValue() != entry.crc) {
      this.delete(this.current);
      throw new Damaged();
    }
  }

  private InputStream open(final Part part, final long offset) throws IOException {
    final HttpURLConnection http = (HttpURLConnection)new URL(this.source.base + part.name).openConnection();
    this.connection = http;
    http.setConnectTimeout(20_000);
    http.setReadTimeout(30_000);
    http.setRequestProperty("Range", "bytes=" + offset + '-');
    http.setRequestProperty("Accept-Encoding", "identity");
    if(this.paused) {
      throw new EOFException();
    }

    final int code = http.getResponseCode();
    if(code == 404 || code == 410 || code == 416) {
      http.disconnect();
      throw new Stop(Result.NOT_AVAILABLE);
    }
    if(code != HttpURLConnection.HTTP_PARTIAL) {
      http.disconnect();
      throw new IOException("HTTP " + code);
    }
    final String range = http.getHeaderField("Content-Range");
    if(range == null || !range.replace(" ", "").equals("bytes" + offset + '-' + (part.size - 1) + '/' + part.size)) {
      http.disconnect();
      throw new Stop(Result.NOT_AVAILABLE);
    }
    return http.getInputStream();
  }

  /** Drops the connection first, or closing the stream would read on to its end. */
  private void close(final InputStream in) {
    final HttpURLConnection http = this.connection;
    this.connection = null;
    if(http != null) {
      http.disconnect();
    }
    if(in != null) {
      try {
        in.close();
      } catch(final IOException ignored) { }
    }
  }

  // ------------------------------------------------------------------
  // Files
  // ------------------------------------------------------------------

  /** Where the next entry of this zip starts, or -1 if it wasn't started. */
  private long savedOffset(final Part part) {
    try {
      final String[] saved = new String(Files.readAllBytes(this.state.toPath()), StandardCharsets.UTF_8).split("\\|");
      if(saved.length == 4 && saved[0].equals(part.name) && saved[1].equals(Long.toString(part.size)) && saved[3].equals(this.root.getName())) {
        return Long.parseLong(saved[2]);
      }
    } catch(final IOException | NumberFormatException ignored) { }
    return -1;
  }

  private void save(final Part part, final long offset) throws IOException {
    this.makeDir(this.work);
    final File next = new File(this.work, "state.new");
    try(final FileOutputStream out = new FileOutputStream(next)) {
      out.write((part.name + '|' + part.size + '|' + offset + '|' + this.root.getName()).getBytes(StandardCharsets.UTF_8));
      this.sync(out);
    } catch(final IOException e) {
      throw new Stop(Result.NO_SPACE);
    }
    this.move(next, this.state);
  }

  private FileOutputStream append(final boolean append) throws Stop {
    try {
      return new FileOutputStream(this.current, append);
    } catch(final IOException e) {
      throw new Stop(Result.NO_SPACE);
    }
  }

  /** Without this, a sudden power off could leave a finished file empty. */
  private void sync(final FileOutputStream out) throws Stop {
    try {
      out.getFD().sync();
    } catch(final IOException e) {
      throw new Stop(Result.NO_SPACE);
    }
  }

  private void move(final File from, final File to) throws Stop {
    try {
      Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    } catch(final IOException e) {
      throw new Stop(Result.NO_SPACE);
    }
  }

  private void makeDir(final File dir) throws Stop {
    if(!dir.isDirectory() && !dir.mkdirs()) {
      throw new Stop(Result.NO_SPACE);
    }
  }

  private void delete(final File file) {
    //noinspection ResultOfMethodCallIgnored
    file.delete();
  }

  private void deleteTree(final File file) {
    final File[] children = file.listFiles();
    if(children != null) {
      for(final File child : children) {
        this.deleteTree(child);
      }
    }
    this.delete(file);
  }

  private long checksum(final File file, final CRC32 crc) throws IOException {
    long size = 0;
    try(final InputStream in = new FileInputStream(file)) {
      final byte[] buffer = new byte[256 * 1024];
      int read;
      while((read = in.read(buffer)) >= 0) {
        if(this.paused) {
          throw new EOFException();
        }
        crc.update(buffer, 0, read);
        size += read;
      }
    }
    return size;
  }

  private void finish() throws Stop {
    if(this.root == this.work) {
      this.move(new File(this.work, FOLDER), new File(this.filesDir, FOLDER));
    }
    this.deleteTree(this.work);
    this.done = this.source.total();
  }

  private static int u16(final byte[] data, final int at) {
    return data[at] & 0xff | (data[at + 1] & 0xff) << 8;
  }

  private static long u32(final byte[] data, final int at) {
    return u16(data, at) | (long)u16(data, at + 2) << 16;
  }

  /** The bytes that arrived are wrong. */
  private static final class Damaged extends IOException { }

  /** Trying again wouldn't help. */
  private static final class Stop extends IOException {
    private final Result result;

    private Stop(final Result result) {
      this.result = result;
    }
  }
}
