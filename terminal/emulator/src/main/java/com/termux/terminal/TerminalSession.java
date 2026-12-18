package com.termux.terminal;

import android.os.Handler;
import android.os.Looper;
import android.os.Message;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Hatch: a terminal session backed by a remote byte stream (SSH today, mosh later)
 * instead of a local subprocess. Rewritten from Termux's TerminalSession (Apache-2.0);
 * the public surface used by TerminalView is kept.
 * <p>
 * Remote output is fed via {@link #feed} from any thread and processed on the main thread.
 * Keyboard input is queued and sent by a writer thread so the network is never touched on main.
 */
public final class TerminalSession extends TerminalOutput {

    /** Where keyboard bytes and size changes go. Called off the main thread. */
    public interface Transport {
        void write(byte[] data, int offset, int count) throws java.io.IOException;

        void resize(int columns, int rows);
    }

    private static final int MSG_NEW_INPUT = 1;
    private static final int MSG_FINISHED = 2;

    public final String mHandle = UUID.randomUUID().toString();

    TerminalEmulator mEmulator;

    final ByteQueue mRemoteToTerminalQueue = new ByteQueue(64 * 1024);
    final ByteQueue mTerminalToRemoteQueue = new ByteQueue(4096);
    private final byte[] mUtf8InputBuffer = new byte[5];

    TerminalSessionClient mClient;
    public String mSessionName;

    private final Integer mTranscriptRows;
    private final Handler mMainThreadHandler = new MainThreadHandler();

    private volatile Transport mTransport;
    private volatile boolean mRunning = true;
    private Thread mWriterThread;

    public TerminalSession(Integer transcriptRows, TerminalSessionClient client) {
        this.mTranscriptRows = transcriptRows;
        this.mClient = client;
    }

    public void updateTerminalSessionClient(TerminalSessionClient client) {
        mClient = client;
        if (mEmulator != null) mEmulator.updateTerminalSessionClient(client);
    }

    /** Connects keyboard output to the remote side and starts the writer thread. */
    public synchronized void attachTransport(Transport transport) {
        mTransport = transport;
        if (mWriterThread == null) {
            mWriterThread = new Thread("HatchTermWriter") {
                @Override
                public void run() {
                    final byte[] buffer = new byte[4096];
                    try {
                        while (true) {
                            int n = mTerminalToRemoteQueue.read(buffer, true);
                            if (n == -1) return;
                            Transport t = mTransport;
                            if (t != null) t.write(buffer, 0, n);
                        }
                    } catch (Exception e) {
                        // Connection gone; the reader side reports it.
                    }
                }
            };
            mWriterThread.start();
        }
        if (mEmulator != null) transport.resize(mEmulator.mColumns, mEmulator.mRows);
    }

    public int getColumns() {
        return mEmulator == null ? 80 : mEmulator.mColumns;
    }

    public int getRows() {
        return mEmulator == null ? 24 : mEmulator.mRows;
    }

    /** Inform the remote pty of the new size and reflow or initialize the emulator. */
    public void updateSize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        if (mEmulator == null) {
            mEmulator = new TerminalEmulator(this, columns, rows, cellWidthPixels, cellHeightPixels, mTranscriptRows, mClient);
            // Drain output that arrived before the view was measured.
            mMainThreadHandler.sendEmptyMessage(MSG_NEW_INPUT);
        } else {
            mEmulator.resize(columns, rows, cellWidthPixels, cellHeightPixels);
        }
        Transport t = mTransport;
        if (t != null) t.resize(columns, rows);
    }

    public String getTitle() {
        return (mEmulator == null) ? null : mEmulator.getTitle();
    }

    /** Remote output; may be called from any thread. Blocks if the emulator falls far behind. */
    public void feed(byte[] data, int count) {
        if (!mRemoteToTerminalQueue.write(data, 0, count)) return;
        mMainThreadHandler.sendEmptyMessage(MSG_NEW_INPUT);
    }

    /** Marks the session as ended and prints [message] into the terminal. Any thread. */
    public void finish(String message) {
        mMainThreadHandler.sendMessage(mMainThreadHandler.obtainMessage(MSG_FINISHED, message));
    }

    /** Write data to the remote side. */
    @Override
    public void write(byte[] data, int offset, int count) {
        if (mRunning) mTerminalToRemoteQueue.write(data, offset, count);
    }

    /** Write the Unicode code point to the terminal encoded in UTF-8. */
    public void writeCodePoint(boolean prependEscape, int codePoint) {
        if (codePoint > 1114111 || (codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
            throw new IllegalArgumentException("Invalid code point: " + codePoint);
        }
        int pos = 0;
        if (prependEscape) mUtf8InputBuffer[pos++] = 27;
        if (codePoint <= 0b1111111) {
            mUtf8InputBuffer[pos++] = (byte) codePoint;
        } else if (codePoint <= 0b11111111111) {
            mUtf8InputBuffer[pos++] = (byte) (0b11000000 | (codePoint >> 6));
            mUtf8InputBuffer[pos++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else if (codePoint <= 0b1111111111111111) {
            mUtf8InputBuffer[pos++] = (byte) (0b11100000 | (codePoint >> 12));
            mUtf8InputBuffer[pos++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            mUtf8InputBuffer[pos++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else {
            mUtf8InputBuffer[pos++] = (byte) (0b11110000 | (codePoint >> 18));
            mUtf8InputBuffer[pos++] = (byte) (0b10000000 | ((codePoint >> 12) & 0b111111));
            mUtf8InputBuffer[pos++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            mUtf8InputBuffer[pos++] = (byte) (0b10000000 | (codePoint & 0b111111));
        }
        write(mUtf8InputBuffer, 0, pos);
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    protected void notifyScreenUpdate() {
        mClient.onTextChanged(this);
    }

    public void reset() {
        mEmulator.reset();
        notifyScreenUpdate();
    }

    /** Stops the writer thread; the caller closes the transport. */
    public void close() {
        mRunning = false;
        mTerminalToRemoteQueue.close();
        mRemoteToTerminalQueue.close();
    }

    public boolean isRunning() {
        return mRunning;
    }

    @Override
    public void titleChanged(String oldTitle, String newTitle) {
        mClient.onTitleChanged(this);
    }

    @Override
    public void onCopyTextToClipboard(String text) {
        mClient.onCopyTextToClipboard(this, text);
    }

    @Override
    public void onPasteTextFromClipboard() {
        mClient.onPasteTextFromClipboard(this);
    }

    @Override
    public void onBell() {
        mClient.onBell(this);
    }

    @Override
    public void onColorsChanged() {
        mClient.onColorsChanged(this);
    }

    private final class MainThreadHandler extends Handler {
        private final byte[] mReceiveBuffer = new byte[16 * 1024];

        MainThreadHandler() {
            super(Looper.getMainLooper());
        }

        @Override
        public void handleMessage(Message msg) {
            if (mEmulator == null) return;
            int n;
            boolean changed = false;
            while ((n = mRemoteToTerminalQueue.read(mReceiveBuffer, false)) > 0) {
                mEmulator.append(mReceiveBuffer, n);
                changed = true;
            }
            if (changed) notifyScreenUpdate();

            if (msg.what == MSG_FINISHED && mRunning) {
                byte[] bytes = ("\r\n\033[0m[" + msg.obj + "]\r\n").getBytes(StandardCharsets.UTF_8);
                mEmulator.append(bytes, bytes.length);
                notifyScreenUpdate();
                close();
                mClient.onSessionFinished(TerminalSession.this);
            }
        }
    }
}
