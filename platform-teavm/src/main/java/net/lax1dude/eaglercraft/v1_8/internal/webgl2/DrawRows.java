/*
 * Copyright (c) 2026 lax1dude / Eagler 26.2. All Rights Reserved.
 *
 * Ported from Incari Client (GPL-3.0 with Minecraft linking exception), ADR 0022.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.jspecify.annotations.Nullable;
import org.teavm.jso.JSObject;
import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.webgl.WebGLBuffer;

/**
 * The rows the multi-draw terrain pipeline reads by {@code gl_DrawID}: one
 * 16-byte row per sub-draw (chunk x, y, z and visibility). Rows are filled from
 * the game's CPU row buffer in draw order, uploaded to a ring of uniform buffer
 * space, and bound at the block's binding point from the batch's first row, so
 * row {@code i} is sub-draw {@code i}.
 */
final class DrawRows {

	static final int ROWS = 128;
	static final int ROW_BYTES = 16;
	private static final int BLOCK_BYTES = ROWS * ROW_BYTES;
	private static final int RING_BYTES = 256 * 1024;

	private final WebGL2RenderingContextExt gl;
	private final WebGLBuffer ring;
	private final int binding;
	private final int alignment;
	private final ByteBuffer rows = ByteBuffer.allocateDirect(BLOCK_BYTES).order(ByteOrder.LITTLE_ENDIAN);
	private final ByteBuffer counts = ByteBuffer.allocateDirect(4 * ROWS).order(ByteOrder.LITTLE_ENDIAN);
	private final ByteBuffer offsets = ByteBuffer.allocateDirect(4 * ROWS).order(ByteOrder.LITTLE_ENDIAN);
	private int count;
	private int next;
	private @Nullable Int8Array rowsView;
	private @Nullable JSObject intViews;

	DrawRows(final WebGL2RenderingContextExt gl, final int binding, final int alignment) {
		this.gl = gl;
		this.binding = binding;
		this.alignment = Math.max(4, alignment);
		this.ring = gl.createBuffer();
		gl.bindBuffer(WebGL2Const.GL_UNIFORM_BUFFER, this.ring);
		gl.bufferData(WebGL2Const.GL_UNIFORM_BUFFER, RING_BYTES + BLOCK_BYTES, WebGL2Const.GL_DYNAMIC_DRAW);
	}

	int binding() {
		return this.binding;
	}

	void clear() {
		this.count = 0;
	}

	int count() {
		return this.count;
	}

	boolean full() {
		return this.count == ROWS;
	}

	/**
	 * Adds one sub-draw's row from the game's tight row buffer (x, y, z,
	 * visibility as 16 bytes) and its index count and byte offset.
	 */
	void add(final ByteBuffer source, final int offset, final int indexCount, final int indexByteOffset) {
		int at = this.count * ROW_BYTES;
		for (int i = 0; i < ROW_BYTES; i += 4) {
			this.rows.putInt(at + i, offset + i + 4 <= source.limit() ? source.getInt(offset + i) : 0);
		}
		this.counts.putInt(this.count * 4, indexCount);
		this.offsets.putInt(this.count * 4, indexByteOffset);
		this.count++;
	}

	/** Draws the batch's sub-draws in one multi-draw, reading 32-bit indices. */
	void multiDraw(final JSObject extension, final int mode) {
		JSObject views = this.intViews;
		if (views == null || !WebGL2MultiDraw.multiDrawElements(extension, mode, views, WebGL2Const.GL_UNSIGNED_INT, this.count)) {
			views = WebGL2MultiDraw.intViews(Int8Array.fromJavaBuffer(this.counts), Int8Array.fromJavaBuffer(this.offsets));
			this.intViews = views;
			WebGL2MultiDraw.multiDrawElements(extension, mode, views, WebGL2Const.GL_UNSIGNED_INT, this.count);
		}
	}

	/** Uploads the batch and binds it as the block, its first row first. */
	void upload() {
		int bytes = this.count * ROW_BYTES;
		if (this.next > RING_BYTES) {
			this.next = 0;
		}
		this.gl.bindBuffer(WebGL2Const.GL_UNIFORM_BUFFER, this.ring);
		Int8Array view = this.rowsView;
		if (view == null || !WebGL2MultiDraw.bufferSubData(this.gl, WebGL2Const.GL_UNIFORM_BUFFER, this.next, view, bytes)) {
			view = Int8Array.fromJavaBuffer(this.rows);
			this.rowsView = view;
			WebGL2MultiDraw.bufferSubData(this.gl, WebGL2Const.GL_UNIFORM_BUFFER, this.next, view, bytes);
		}
		this.gl.bindBufferRange(WebGL2Const.GL_UNIFORM_BUFFER, this.binding, this.ring, this.next, BLOCK_BYTES);
		this.next += (bytes + this.alignment - 1) / this.alignment * this.alignment;
	}
}
