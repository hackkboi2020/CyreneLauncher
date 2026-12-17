package orbis.launcher;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** A text file as editable lines. Reading and writing keep the file's line endings and final newline. */
final class TextFile {
    static final int MAX_LINES = 20000;

    final List<String> lines;
    private final String newline;
    private final boolean trailingNewline;

    private TextFile(List<String> lines, String newline, boolean trailingNewline) {
        this.lines = lines;
        this.newline = newline;
        this.trailingNewline = trailingNewline;
    }

    static TextFile read(Path file) throws IOException {
        long size = Files.size(file);
        if (size > FileBrowser.MAX_EDIT_BYTES) throw new IOException("File is too large to edit here (" + FileBrowser.size(size) + ").");
        byte[] bytes = Files.readAllBytes(file);
        for (byte b : bytes) if (b == 0) throw new IOException("Binary file; only text files can be edited.");
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException notText) {
            throw new IOException("Not valid UTF-8 text; only text files can be edited.");
        }
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        boolean trailing = text.endsWith("\n");
        List<String> lines = new ArrayList<>(List.of(text.split("\r?\n", -1)));
        if (trailing) lines.remove(lines.size() - 1);
        if (lines.isEmpty()) lines.add("");
        if (lines.size() > MAX_LINES) throw new IOException("Too many lines to edit here (" + lines.size() + ").");
        return new TextFile(lines, newline, trailing);
    }

    /** Writes through a temporary file next to the target, so a failed save never leaves a half-written file. */
    void write(Path file) throws IOException {
        String body = String.join(newline, lines) + (trailingNewline ? newline : "");
        Path temporary = Files.createTempFile(file.toAbsolutePath().getParent(), ".edit-", ".tmp");
        try {
            Files.write(temporary, body.getBytes(StandardCharsets.UTF_8));
            try { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
