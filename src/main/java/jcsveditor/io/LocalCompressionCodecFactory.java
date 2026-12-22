package jcsveditor.io;

import com.github.luben.zstd.Zstd;
import io.airlift.compress.lz4.Lz4Compressor;
import io.airlift.compress.lz4.Lz4Decompressor;
import org.apache.parquet.bytes.BytesInput;
import org.apache.parquet.compression.CompressionCodecFactory;
import org.apache.parquet.hadoop.metadata.CompressionCodecName;
import org.xerial.snappy.Snappy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Lightweight {@link CompressionCodecFactory} that decompresses and compresses Parquet pages
 * directly in Java/JNI without initializing Hadoop's codec configuration stack.
 *
 * <p>Supports UNCOMPRESSED, GZIP, SNAPPY, ZSTD, LZ4, and LZ4_RAW.</p>
 */
public class LocalCompressionCodecFactory implements CompressionCodecFactory {

    @Override
    public BytesInputCompressor getCompressor(CompressionCodecName codecName) {
        return switch (codecName) {
            case UNCOMPRESSED -> new UncompressedCompressor();
            case GZIP -> new GzipCompressor();
            case SNAPPY -> new SnappyCompressor();
            case ZSTD -> new ZstdCompressor();
            case LZ4_RAW -> new Lz4RawCompressor();
            default -> throw new UnsupportedOperationException("Unsupported Parquet write codec: " + codecName);
        };
    }

    @Override
    public BytesInputDecompressor getDecompressor(CompressionCodecName codecName) {
        return switch (codecName) {
            case UNCOMPRESSED -> new UncompressedDecompressor();
            case GZIP -> new GzipDecompressor();
            case SNAPPY -> new SnappyDecompressor();
            case ZSTD -> new ZstdDecompressor();
            case LZ4_RAW -> new Lz4RawDecompressor();
            case LZ4 -> new Lz4HadoopOrRawDecompressor();
            default -> throw new UnsupportedOperationException("Unsupported Parquet compression codec: " + codecName);
        };
    }

    @Override
    public void release() {
        // Stateless codecs; nothing to release.
    }

    private static byte[] readBytes(ByteBuffer buffer, int length) {
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        return bytes;
    }

    private static byte[] toBytes(BytesInput bytes) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream((int) Math.min(bytes.size(), Integer.MAX_VALUE));
        bytes.writeAllTo(baos);
        return baos.toByteArray();
    }

    private static final class UncompressedDecompressor implements BytesInputDecompressor {
        @Override
        public BytesInput decompress(BytesInput bytes, int uncompressedSize) {
            return bytes;
        }

        @Override
        public void decompress(ByteBuffer input, int compressedSize, ByteBuffer output, int uncompressedSize) {
            ByteBuffer slice = input.slice();
            slice.limit(compressedSize);
            output.put(slice);
            input.position(input.position() + compressedSize);
        }

        @Override
        public void release() {
        }
    }

    private static final class UncompressedCompressor implements BytesInputCompressor {
        @Override
        public BytesInput compress(BytesInput bytes) {
            return bytes;
        }

        @Override
        public CompressionCodecName getCodecName() {
            return CompressionCodecName.UNCOMPRESSED;
        }

        @Override
        public void release() {
        }
    }

    private static final class GzipDecompressor implements BytesInputDecompressor {
        @Override
        public BytesInput decompress(BytesInput bytes, int uncompressedSize) throws IOException {
            byte[] compressed = toBytes(bytes);
            byte[] out = decompressArray(compressed, uncompressedSize);
            return BytesInput.from(out);
        }

        @Override
        public void decompress(ByteBuffer input, int compressedSize, ByteBuffer output, int uncompressedSize) throws IOException {
            byte[] compressed = readBytes(input, compressedSize);
            output.put(decompressArray(compressed, uncompressedSize));
        }

        private byte[] decompressArray(byte[] compressed, int uncompressedSize) throws IOException {
            try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
                 ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(uncompressedSize, 64))) {
                gzip.transferTo(baos);
                return baos.toByteArray();
            }
        }

        @Override
        public void release() {
        }
    }

    private static final class GzipCompressor implements BytesInputCompressor {
        @Override
        public BytesInput compress(BytesInput bytes) throws IOException {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
                bytes.writeAllTo(gzip);
            }
            return BytesInput.from(baos.toByteArray());
        }

        @Override
        public CompressionCodecName getCodecName() {
            return CompressionCodecName.GZIP;
        }

        @Override
        public void release() {
        }
    }

    private static final class SnappyDecompressor implements BytesInputDecompressor {
        @Override
        public BytesInput decompress(BytesInput bytes, int uncompressedSize) throws IOException {
            byte[] compressed = toBytes(bytes);
            byte[] uncompressed = new byte[uncompressedSize];
            int actual = Snappy.uncompress(compressed, 0, compressed.length, uncompressed, 0);
            return BytesInput.from(uncompressed, 0, actual);
        }

        @Override
        public void decompress(ByteBuffer input, int compressedSize, ByteBuffer output, int uncompressedSize) throws IOException {
            byte[] compressed = readBytes(input, compressedSize);
            byte[] uncompressed = new byte[uncompressedSize];
            int actual = Snappy.uncompress(compressed, 0, compressed.length, uncompressed, 0);
            output.put(uncompressed, 0, actual);
        }

        @Override
        public void release() {
        }
    }

    private static final class SnappyCompressor implements BytesInputCompressor {
        @Override
        public BytesInput compress(BytesInput bytes) throws IOException {
            byte[] raw = toBytes(bytes);
            return BytesInput.from(Snappy.compress(raw));
        }

        @Override
        public CompressionCodecName getCodecName() {
            return CompressionCodecName.SNAPPY;
        }

        @Override
        public void release() {
        }
    }

    private static final class ZstdDecompressor implements BytesInputDecompressor {
        @Override
        public BytesInput decompress(BytesInput bytes, int uncompressedSize) throws IOException {
            byte[] compressed = toBytes(bytes);
            byte[] uncompressed = new byte[uncompressedSize];
            long actual = Zstd.decompress(uncompressed, compressed);
            if (Zstd.isError(actual)) {
                throw new IOException("ZSTD decompression failed: " + Zstd.getErrorName(actual));
            }
            return BytesInput.from(uncompressed, 0, (int) actual);
        }

        @Override
        public void decompress(ByteBuffer input, int compressedSize, ByteBuffer output, int uncompressedSize) throws IOException {
            byte[] compressed = readBytes(input, compressedSize);
            byte[] uncompressed = new byte[uncompressedSize];
            long actual = Zstd.decompress(uncompressed, compressed);
            if (Zstd.isError(actual)) {
                throw new IOException("ZSTD decompression failed: " + Zstd.getErrorName(actual));
            }
            output.put(uncompressed, 0, (int) actual);
        }

        @Override
        public void release() {
        }
    }

    private static final class ZstdCompressor implements BytesInputCompressor {
        @Override
        public BytesInput compress(BytesInput bytes) throws IOException {
            return BytesInput.from(Zstd.compress(toBytes(bytes)));
        }

        @Override
        public CompressionCodecName getCodecName() {
            return CompressionCodecName.ZSTD;
        }

        @Override
        public void release() {
        }
    }

    private static final class Lz4RawDecompressor implements BytesInputDecompressor {
        private final Lz4Decompressor decompressor = new Lz4Decompressor();

        @Override
        public BytesInput decompress(BytesInput bytes, int uncompressedSize) throws IOException {
            byte[] compressed = toBytes(bytes);
            byte[] uncompressed = new byte[uncompressedSize];
            int actual = decompressor.decompress(compressed, 0, compressed.length, uncompressed, 0, uncompressedSize);
            return BytesInput.from(uncompressed, 0, actual);
        }

        @Override
        public void decompress(ByteBuffer input, int compressedSize, ByteBuffer output, int uncompressedSize) throws IOException {
            byte[] compressed = readBytes(input, compressedSize);
            byte[] uncompressed = new byte[uncompressedSize];
            int actual = decompressor.decompress(compressed, 0, compressed.length, uncompressed, 0, uncompressedSize);
            output.put(uncompressed, 0, actual);
        }

        @Override
        public void release() {
        }
    }

    private static final class Lz4RawCompressor implements BytesInputCompressor {
        private final Lz4Compressor compressor = new Lz4Compressor();

        @Override
        public BytesInput compress(BytesInput bytes) throws IOException {
            byte[] raw = toBytes(bytes);
            byte[] compressed = new byte[compressor.maxCompressedLength(raw.length)];
            int actual = compressor.compress(raw, 0, raw.length, compressed, 0, compressed.length);
            return BytesInput.from(compressed, 0, actual);
        }

        @Override
        public CompressionCodecName getCodecName() {
            return CompressionCodecName.LZ4_RAW;
        }

        @Override
        public void release() {
        }
    }

    /**
     * Handles legacy Parquet LZ4 pages (Hadoop framed blocks: big-endian uncompressed block length
     * followed by big-endian compressed sub-block length + raw LZ4 payload), with fallback to raw LZ4.
     */
    private static final class Lz4HadoopOrRawDecompressor implements BytesInputDecompressor {
        private final Lz4Decompressor decompressor = new Lz4Decompressor();

        @Override
        public BytesInput decompress(BytesInput bytes, int uncompressedSize) throws IOException {
            byte[] compressed = toBytes(bytes);
            byte[] uncompressed = decompressBytes(compressed, uncompressedSize);
            return BytesInput.from(uncompressed);
        }

        @Override
        public void decompress(ByteBuffer input, int compressedSize, ByteBuffer output, int uncompressedSize) throws IOException {
            byte[] compressed = readBytes(input, compressedSize);
            output.put(decompressBytes(compressed, uncompressedSize));
        }

        private byte[] decompressBytes(byte[] compressed, int uncompressedSize) throws IOException {
            try {
                return decompressHadoopFramed(compressed, uncompressedSize);
            } catch (RuntimeException | IOException ignored) {
                byte[] uncompressed = new byte[uncompressedSize];
                int actual = decompressor.decompress(compressed, 0, compressed.length, uncompressed, 0, uncompressedSize);
                if (actual == uncompressedSize) {
                    return uncompressed;
                }
                byte[] trimmed = new byte[actual];
                System.arraycopy(uncompressed, 0, trimmed, 0, actual);
                return trimmed;
            }
        }

        private byte[] decompressHadoopFramed(byte[] compressed, int uncompressedSize) throws IOException {
            ByteBuffer in = ByteBuffer.wrap(compressed);
            byte[] out = new byte[uncompressedSize];
            int outOffset = 0;

            while (in.remaining() >= 4 && outOffset < uncompressedSize) {
                int blockUncompressed = in.getInt();
                if (blockUncompressed < 0 || outOffset + blockUncompressed > uncompressedSize) {
                    throw new IOException("Invalid Hadoop LZ4 block header");
                }
                int blockRemaining = blockUncompressed;
                while (blockRemaining > 0) {
                    if (in.remaining() < 4) {
                        throw new IOException("Truncated Hadoop LZ4 sub-block");
                    }
                    int subCompressed = in.getInt();
                    if (subCompressed < 0 || subCompressed > in.remaining()) {
                        throw new IOException("Invalid Hadoop LZ4 sub-block length");
                    }
                    int pos = in.position();
                    int written = decompressor.decompress(
                            compressed, pos, subCompressed, out, outOffset, blockRemaining);
                    in.position(pos + subCompressed);
                    outOffset += written;
                    blockRemaining -= written;
                }
            }

            if (outOffset != uncompressedSize) {
                throw new IOException("Incomplete Hadoop LZ4 stream");
            }
            return out;
        }

        @Override
        public void release() {
        }
    }
}
