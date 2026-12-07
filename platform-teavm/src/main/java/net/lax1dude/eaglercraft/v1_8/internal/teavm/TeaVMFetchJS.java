/*
 * Copyright (c) 2022-2024 lax1dude. All Rights Reserved.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 * IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT,
 * INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT
 * NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY,
 * WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * 
 */

package net.lax1dude.eaglercraft.v1_8.internal.teavm;

import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.typedarrays.ArrayBuffer;

//HACK!HACK! hack for teavm to allow fetch to be used in a way that is compatible with the existing Eaglercraft codebase
// fuck

public class TeaVMFetchJS {

	@JSFunctor
	public static interface FetchHandler extends JSObject {
		void onFetch(ArrayBuffer data);
	}

	@JSBody(params = { }, script = "return (typeof fetch === \"function\");")
	public static native boolean checkFetchSupport();

	@JSBody(params = { "uri", "forceCache", "callback" }, script = "var progress=(typeof window!=='undefined'&&window.__eaglerAssetDownloadProgress);"
			+ "var serverEPK=function(){return /\\.epk(?:[?#]|$)/i.test(uri)&&!/(?:^|\\/)(?:sounds|music)\\.epk(?:[?#]|$)/i.test(uri);};"
			+ "var cacheEPK=function(arr){if(!serverEPK()||!arr)return Promise.resolve();"
			+ "if(typeof caches==='undefined'||typeof Response==='undefined'){console.warn('[BrowserRuntime] Cache Storage unavailable; server EPK will not be available offline: '+uri);return Promise.resolve();}"
			+ "try{return caches.open('eagler-server-epk-v1').then(function(c){return c.put(uri,new Response(arr,{headers:{'Content-Type':'application/octet-stream'}}));})"
			+ ".catch(function(e){console.warn('[BrowserRuntime] Could not cache server EPK for offline use: '+uri,e);});}"
			+ "catch(e){console.warn('[BrowserRuntime] Could not cache server EPK for offline use: '+uri,e);return Promise.resolve();}};"
			+ "var download=function(){"
			+ "if(progress && forceCache==='force-cache' && /\\.epk(?:[?#]|$)/i.test(uri) && typeof XMLHttpRequest==='function'){"
			+ " var x=new XMLHttpRequest(); x.responseType='arraybuffer';"
			+ " x.addEventListener('progress',function(e){try{progress(uri,e.loaded||0,e.lengthComputable?e.total:0,false);}catch(z){}});"
			+ " x.addEventListener('load',function(){var s=x.status;if(s===0||(s>=200&&s<400)){cacheEPK(x.response).then(function(){try{progress(uri,(x.response&&x.response.byteLength)||0,(x.response&&x.response.byteLength)||0,true);}catch(z){}callback(x.response);});}else callback(null);});"
			+ " x.addEventListener('error',function(){callback(null);}); x.open('GET',uri,true); x.send(); return; }"
			+ "fetch(uri, { cache: forceCache, mode: 'cors', redirect: 'follow' })"
			+ ".then(function(res) { if(!res.ok){console.error('[BrowserRuntime] Download failed: '+uri+' -> HTTP '+res.status+' '+res.statusText+' ('+(res.url||uri)+')'); callback(null); return null;} return res.arrayBuffer(); })"
			+ ".then(function(arr) { if(arr===null)return; return cacheEPK(arr).then(function(){if(progress&&/\\.epk(?:[?#]|$)/i.test(uri)){try{progress(uri,arr.byteLength,arr.byteLength,true);}catch(z){}} callback(arr);}); })"
			+ ".catch(function(err) { console.error('[BrowserRuntime] Download failed: '+uri+' (network, mixed-content, or CORS error)',err); callback(null); });};"
			+ "if(forceCache==='force-cache'&&serverEPK()&&typeof caches!=='undefined'){"
			+ "caches.open('eagler-server-epk-v1').then(function(c){return c.match(uri);})"
			+ ".then(function(r){return r?r.arrayBuffer():null;})"
			+ ".then(function(arr){if(arr!==null){if(progress)try{progress(uri,arr.byteLength,arr.byteLength,true);}catch(z){}callback(arr);}else download();})"
			+ ".catch(function(e){console.warn('[BrowserRuntime] Offline EPK cache lookup failed: '+uri,e);download();});"
			+ "}else download();")
	public static native void doFetchDownload(String uri, String forceCache, FetchHandler callback);

	@JSBody(params = { "uri", "callback" }, script = "var eag = function(xhrObj){xhrObj.responseType = \"arraybuffer\";"
			+ "xhrObj.addEventListener(\"load\", function(evt) { var stat = xhrObj.status; if(stat === 0 || (stat >= 200 && stat < 400)) { callback(xhrObj.response); } else { callback(null); } });"
			+ "xhrObj.addEventListener(\"error\", function(evt) { callback(null); });"
			+ "xhrObj.open(\"GET\", uri, true); xhrObj.send();}; eag(new XMLHttpRequest());")
	public static native void doXHRDownload(String uri, FetchHandler callback);

}
