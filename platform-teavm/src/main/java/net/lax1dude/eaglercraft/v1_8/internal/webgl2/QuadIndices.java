/*
 * Copyright (c) 2026 lax1dude / Eagler 26.2. All Rights Reserved.
 *
 * Ported from Incari Client (GPL-3.0 with Minecraft linking exception), ADR 0022.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import org.jspecify.annotations.Nullable;
import org.teavm.jso.webgl.WebGLBuffer;

/**
 * The backend's own 32-bit index buffer of sequential quads (0 1 2 2 3 0,
 * 4 5 6 6 7 4, ...), as long as the largest vertex heap drawn from needs.
 * WebGL2 has no base vertex, so a terrain section drawn from vertex {@code v}
 * of a shared buffer is read from quad {@code v / 4} instead: the indices there
 * already count from {@code v}. Every section of a heap can then share one
 * multi-draw.
 */
final class QuadIndices {

	private static final int MIN_INDICES = 6 * 16384;

	private final WebGL2RenderingContextExt gl;
	private @Nullable WebGLBuffer buffer;
	private int indices;

	QuadIndices(final WebGL2RenderingContextExt gl) {
		this.gl = gl;
	}

	/** Binds the buffer as the element array, grown to hold at least {@code needed} indices. */
	void bind(final long needed) {
		if (needed > Integer.MAX_VALUE / 4) {
			throw new IllegalArgumentException("A quad index buffer of " + needed + " indices is too large");
		}
		WebGLBuffer current = this.buffer;
		if (current == null || needed > this.indices) {
			int size = Math.max(MIN_INDICES, this.indices);
			while (size < needed) {
				size = (int) Math.min((long) size * 2, Integer.MAX_VALUE / 4 / 6 * 6);
			}
			if (current == null) {
				current = this.gl.createBuffer();
				this.buffer = current;
			}
			this.gl.bindBuffer(WebGL2Const.GL_ELEMENT_ARRAY_BUFFER, current);
			WebGL2MultiDraw.uploadQuadIndices(this.gl, size);
			this.indices = size;
			return;
		}
		this.gl.bindBuffer(WebGL2Const.GL_ELEMENT_ARRAY_BUFFER, current);
	}

	int size() {
		return this.indices;
	}
}
