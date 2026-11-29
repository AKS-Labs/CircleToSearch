/*
 *
 *  * Copyright (C) 2025 AKS-Labs (original author)
 *  *
 *  * This program is free software: you can redistribute it and/or modify
 *  * it under the terms of the GNU General Public License as published by
 *  * the Free Software Foundation, either version 3 of the License, or
 *  * (at your option) any later version.
 *  *
 *  * This program is distributed in the hope that it will be useful,
 *  * but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  * GNU General Public License for more details.
 *  *
 *  * You should have received a copy of the GNU General Public License
 *  * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.akslabs.circletosearch.utils

import com.akslabs.circletosearch.data.SearchEngine
import org.json.JSONObject

/**
 * Generates the injected automation script for AI-chat engine tabs (Phase 1:
 * Duck.ai). The tab loads the real chat site and the script drives the page's
 * own UI — hidden file input, composer, send button — so the site's own code
 * performs the upload with its own tokens. No private APIs, no synthetic HTTP.
 *
 * Golden rules (see guide.md §0):
 *  - fail-open: any missing element stops the script and the tab stays usable;
 *  - console logs (`AIPOST[<Engine>] <step>`) are the ONLY feedback channel —
 *    evaluateJavascript does not await the returned Promise;
 *  - the script never sends the prompt without its image: "send button became
 *    enabled by the attachment alone" is the attach-confirmation signal.
 */
object AiChatUploader {

    /**
     * Builds the one-shot autopost script for [engine]. [image] is the encoded
     * circle crop, [prompt] the composer text sent alongside it. The script is
     * idempotent per document (`window.__stAutopost`), so repeated injections
     * across redirects/reloads are safe; the screen consumes the pending payload
     * only when the console reports `sent`.
     */
    fun autopostScript(engine: SearchEngine, image: EncodedImage, prompt: String): String {
        // Base64 needs no escaping; prompt and selectors may contain quotes —
        // both go in JSON-quoted.
        val quotedPrompt = JSONObject.quote(prompt)
        // Send-button selector per engine (guide §5: selectors drift — re-verify
        // at 360×740 before rewriting):
        //  - duck.ai: the only button[type=submit]; aria-label "Ask" on desktop,
        //    "Send" at phone width.
        //  - Brave Leo (search.brave.com/ask): button[aria-label="Ask"] with
        //    type="button" — the page's only type=submit is a sidebar "Close",
        //    so duck.ai's submit-based selector would miss it.
        val sendSelector = when (engine) {
            is SearchEngine.DuckAI ->
                "button[type=submit][aria-label=\"Ask\"], button[type=submit][aria-label=\"Send\"], button[type=submit]"
            is SearchEngine.BraveLeo ->
                "button[aria-label=\"Ask\"]"
            else -> return ""
        }
        val quotedSendSelector = JSONObject.quote(sendSelector)
        return """
            (function () {
              // Stage guard: 'sent' (this document already delivered the chat) and
              // 'running' (another instance of this script is mid-flow — a second
              // concurrent instance would re-attach after the first one sent and
              // duplicate the upload) both block re-runs. Only a FAILED attempt
              // allows a re-injection to retry the whole flow, and the Kotlin side
              // only re-injects while the payload is still pending.
              if (window.__stAutopostStage === 'sent' || window.__stAutopostStage === 'running') return;
              window.__stAutopostStage = 'running';
              var ENGINE = ${JSONObject.quote(engine.name)};
              var B64 = "${image.base64}";
              var PROMPT = $quotedPrompt;
              var SEND_SEL = $quotedSendSelector;
              function log(m) { try { console.warn('AIPOST[' + ENGINE + '] ' + m); } catch (e) {} }
              function fail(m) { window.__stAutopostStage = 'failed'; log(m); return m; }
              function q(sel) { try { return document.querySelector(sel); } catch (e) { return null; } }
              function waitFor(fn, ms) {
                return new Promise(function (res) {
                  var t0 = Date.now();
                  var h = setInterval(function () {
                    var v = null;
                    try { v = fn(); } catch (e) {}
                    if (v) { clearInterval(h); res(v); }
                    else if (Date.now() - t0 > ms) { clearInterval(h); res(null); }
                  }, 300);
                });
              }
              function attach(input) {
                var bin = atob(B64), bytes = new Uint8Array(bin.length);
                for (var k = 0; k < bin.length; k++) bytes[k] = bin.charCodeAt(k);
                var dt = new DataTransfer();
                dt.items.add(new File([bytes], 'image.jpg', { type: 'image/jpeg' }));
                input.files = dt.files;
                input.dispatchEvent(new Event('change', { bubbles: true }));
              }
              function fillTextarea(ta, text) {
                var set = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set;
                set.call(ta, text);
                ta.dispatchEvent(new Event('input', { bubbles: true }));
              }
              function firstEnabled(sel) {
                var list = document.querySelectorAll(sel);
                for (var i = 0; i < list.length; i++) if (!list[i].disabled) return list[i];
                return null;
              }
              async function run() {
                var input = await waitFor(function () { return q('input[type=file]'); }, 15000);
                if (!input) return fail('no-file-input');
                // The page can still be hydrating when this script first runs: the
                // change event may fire before the site's own listener is bound,
                // and the attachment never registers. Re-attach until the send
                // button enables (attachment registered) or the window ends — the
                // site replaces the input's file per change, so re-dispatching the
                // same single file cannot stack duplicates.
                var send = null;
                for (var attempt = 0; attempt < 6 && !send; attempt++) {
                  if (attempt > 0) log('attach-retry ' + attempt);
                  attach(input);
                  send = await waitFor(function () { return firstEnabled(SEND_SEL); }, 4500);
                }
                // Attachment-confirmed == send button became enabled by the
                // attachment alone (empty composer keeps it disabled). This is the
                // signal that the image was registered; it also prevents ever
                // sending a prompt without its image.
                if (!send) return fail('attach-failed');
              var composer = await waitFor(function () { return q('textarea'); }, 10000);
              if (!composer) return fail('no-composer');
              fillTextarea(q('textarea') || composer, PROMPT);
              await new Promise(function (r) { setTimeout(r, 400); });
              // The keyboard opening or a viewport relayout can recreate the
              // composer node mid-flow — verify the text landed and re-fill
              // against the fresh node before sending.
              var check = q('textarea');
              if (!check || check.value !== PROMPT) {
                fillTextarea(check || composer, PROMPT);
                await new Promise(function (r) { setTimeout(r, 300); });
              }
              send = firstEnabled(SEND_SEL);
              if (!send) return fail('send-failed');
              send.click();
              window.__stAutopostStage = 'sent';
              log('sent');
              return 'sent';
              }
              run();
            })()
        """.trimIndent()
    }
}
