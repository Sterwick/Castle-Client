/*
 * Copyright (c) 2026 lax1dude / Eagler 26.2. All Rights Reserved.
 *
 * Ported from Incari Client (GPL-3.0 with Minecraft linking exception).
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import org.teavm.jso.JSBody;
import org.teavm.jso.JSObject;
import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.webgl.WebGL2RenderingContext;

/**
 * The small JS surface WEBGL_multi_draw needs beyond TeaVM's WebGL2 binding:
 * extension lookup, the multiDrawElementsWEBGL call, a kept Int32Array view of
 * the counts/offsets buffers, and the backend's sequential-quad index upload.
 */
final class WebGL2MultiDraw {

	private WebGL2MultiDraw() {
	}

	@JSBody(params = "gl", script = "return gl.getExtension('WEBGL_multi_draw');")
	static native JSObject extension(WebGL2RenderingContext gl);

	/** The page's {@code ?multidraw=off} keeps the stock per-section terrain path, to compare. */
	@JSBody(params = {}, script = "return !/[?&]multidraw=off(?:&|$)/.test(window.location.search);")
	static native boolean allowMultiDraw();

	@JSBody(params = { "counts", "offsets" }, script = "return { counts: new Int32Array(counts.buffer, counts.byteOffset, counts.byteLength >> 2),"
			+ " offsets: new Int32Array(offsets.buffer, offsets.byteOffset, offsets.byteLength >> 2) };")
	static native JSObject intViews(Int8Array counts, Int8Array offsets);

	@JSBody(params = { "extension", "mode", "views", "type", "count" }, script = "if (views.counts.length === 0) return false;"
			+ " extension.multiDrawElementsWEBGL(mode, views.counts, 0, type, views.offsets, 0, count); return true;")
	static native boolean multiDrawElements(JSObject extension, int mode, JSObject views, int type, int count);

	@JSBody(params = { "gl", "target", "offset", "view", "bytes" }, script = "if (view.length === 0 && bytes > 0) return false;"
			+ " gl.bufferSubData(target, offset, view, 0, bytes); return true;")
	static native boolean bufferSubData(WebGL2RenderingContext gl, int target, int offset, Int8Array view, int bytes);

	@JSBody(params = { "gl", "indices" }, script = "var data = new Uint32Array(indices);"
			+ " for (var i = 0, v = 0; i + 6 <= indices; i += 6, v += 4) {"
			+ "  data[i] = v; data[i + 1] = v + 1; data[i + 2] = v + 2;"
			+ "  data[i + 3] = v + 2; data[i + 4] = v + 3; data[i + 5] = v; }"
			+ " gl.bufferData(0x8893, data, 0x88E4);")
	static native void uploadQuadIndices(WebGL2RenderingContext gl, int indices);
}
