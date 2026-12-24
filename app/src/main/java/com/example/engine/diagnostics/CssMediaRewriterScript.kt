package com.example.engine.diagnostics

/**
 * Rewrites mobile-triggering CSS @media rules (pointer: coarse, hover: none, handheld,
 * narrow max-device-width, orientation: portrait) to desktop equivalents in real time across
 * same-origin stylesheets and <style> elements, while auditing any CORS-locked stylesheets.
 */
object CssMediaRewriterScript {

    /**
     * Builds a CSP-safe JavaScript helper `(function(w) { ... })` that can be invoked directly
     * against the top window or any same-origin / dynamic iframe `contentWindow` without `eval`.
     */
    fun buildCssRewriterForTargetExpr(): String = """
        (function(w) {
          try {
            if (!w) return;
            const doc = w.document;
            if (!doc) return;
            if (w.__obCssRewriterInstalled) {
              if (typeof w.__obRewriteCssMedia === 'function') w.__obRewriteCssMedia();
              return;
            }
            try {
              Object.defineProperty(w, '__obCssRewriterInstalled', { value: true, configurable: true, enumerable: false });
            } catch (_) {
              w.__obCssRewriterInstalled = true;
            }

            const auditState = { rewritten: 0, corsBlocked: 0, samples: [], corsUrls: [] };
            const seenCors = Object.create(null);
            const seenSamples = Object.create(null);

            const pushTelemetry = function(cat, sev, target, val, detail) {
              try {
                if (typeof w.__obPushTelemetry === 'function') {
                  w.__obPushTelemetry(cat, sev, target, val, detail);
                }
              } catch (_) {}
            };

            const rewriteMediaText = function(rawText) {
              if (!rawText) return rawText;
              let next = rawText;
              next = next.replace(/\(\s*(?:any-)?pointer\s*:\s*coarse\s*\)/gi, '(max-width: 0px)');
              next = next.replace(/\(\s*(?:any-)?pointer\s*:\s*none\s*\)/gi, '(max-width: 0px)');
              next = next.replace(/\(\s*(?:any-)?hover\s*:\s*none\s*\)/gi, '(max-width: 0px)');
              next = next.replace(/\(\s*(?:any-)?pointer\s*:\s*fine\s*\)/gi, '(min-width: 1px)');
              next = next.replace(/\(\s*(?:any-)?hover\s*:\s*hover\s*\)/gi, '(min-width: 1px)');
              next = next.replace(/\(\s*(?:any-)?hover\s*\)/gi, '(min-width: 1px)');
              next = next.replace(/\(\s*orientation\s*:\s*portrait\s*\)/gi, '(max-width: 0px)');
              next = next.replace(/\(\s*orientation\s*:\s*landscape\s*\)/gi, '(min-width: 1px)');
              next = next.replace(/\bhandheld\b/gi, '(max-width: 0px)');
              next = next.replace(/\(\s*max-device-(?:width|height)\s*:\s*(\d+(?:\.\d+)?)(px|em|rem)?\s*\)/gi, function(m, num, unit) {
                const v = parseFloat(num);
                const px = (unit === 'em' || unit === 'rem') ? v * 16 : v;
                return (px <= 1100) ? '(max-width: 0px)' : m;
              });
              return next;
            };

            const processRuleList = function(ruleList) {
              if (!ruleList) return;
              for (let i = 0; i < ruleList.length; i++) {
                const rule = ruleList[i];
                if (!rule) continue;
                if (rule.media && typeof rule.media.mediaText === 'string') {
                  const orig = rule.media.mediaText;
                  if (!rule.__obMediaDone) {
                    const updated = rewriteMediaText(orig);
                    if (updated !== orig) {
                      try {
                        rule.media.mediaText = updated;
                        rule.__obMediaDone = true;
                        auditState.rewritten++;
                        if (!seenSamples[orig] && auditState.samples.length < 12) {
                          seenSamples[orig] = true;
                          const sample = orig + ' -> ' + updated;
                          auditState.samples.push(sample);
                          pushTelemetry('CSS_MEDIA', 'REWRITTEN', '@media rewrite', orig.slice(0, 110), updated.slice(0, 110));
                        }
                      } catch (_) {}
                    } else {
                      rule.__obMediaDone = true;
                    }
                  }
                }
                if (rule.cssRules) {
                  try { processRuleList(rule.cssRules); } catch (_) {}
                }
              }
            };

            const scanSheets = function() {
              try {
                const d = w.document;
                if (!d || !d.styleSheets) return;
                const sheets = d.styleSheets;
                for (let s = 0; s < sheets.length; s++) {
                  const sheet = sheets[s];
                  if (!sheet) continue;
                  try {
                    if (sheet.media && typeof sheet.media.mediaText === 'string' && !sheet.__obSheetMediaDone) {
                      const origSheetMedia = sheet.media.mediaText;
                      const updSheetMedia = rewriteMediaText(origSheetMedia);
                      if (updSheetMedia !== origSheetMedia) {
                        sheet.media.mediaText = updSheetMedia;
                        auditState.rewritten++;
                        pushTelemetry('CSS_MEDIA', 'REWRITTEN', '<link/style media>', origSheetMedia.slice(0, 110), updSheetMedia.slice(0, 110));
                      }
                      sheet.__obSheetMediaDone = true;
                    }
                  } catch (_) {}
                  try {
                    const rules = sheet.cssRules;
                    if (rules) processRuleList(rules);
                  } catch (secErr) {
                    const href = sheet.href || 'inline-or-cors-sheet';
                    if (!seenCors[href]) {
                      seenCors[href] = true;
                      auditState.corsBlocked++;
                      if (auditState.corsUrls.length < 10) auditState.corsUrls.push(href);
                      pushTelemetry('CSS_MEDIA', 'WARNING', 'CORS stylesheet (read-only)', href.slice(0, 140), 'Native CSS @media cannot be edited cross-origin');
                    }
                  }
                }
              } catch (_) {}
            };

            try {
              Object.defineProperty(w, '__obRewriteCssMedia', {
                value: scanSheets,
                configurable: true,
                enumerable: false
              });
              Object.defineProperty(w, '__obGetCssAudit', {
                value: function() { return auditState; },
                configurable: true,
                enumerable: false
              });
            } catch (_) {
              w.__obRewriteCssMedia = scanSheets;
              w.__obGetCssAudit = function() { return auditState; };
            }

            scanSheets();
            if (doc.readyState === 'loading') {
              doc.addEventListener('DOMContentLoaded', scanSheets, { once: true });
            }
            w.addEventListener('load', scanSheets, { once: true });
            const ObsCtor = w.MutationObserver || (typeof MutationObserver !== 'undefined' ? MutationObserver : null);
            if (ObsCtor) {
              let cssTimer = 0;
              const scheduleScan = function() {
                if (cssTimer) return;
                cssTimer = w.setTimeout(function() {
                  cssTimer = 0;
                  scanSheets();
                }, 60);
              };
              const obs = new ObsCtor(function(mutations) {
                for (let i = 0; i < mutations.length; i++) {
                  const added = mutations[i].addedNodes;
                  if (!added) continue;
                  for (let j = 0; j < added.length; j++) {
                    const n = added[j];
                    if (n && n.nodeType === 1 && (n.tagName === 'STYLE' || n.tagName === 'LINK')) {
                      if (n.tagName === 'LINK') {
                        try { n.addEventListener('load', scanSheets, { once: true }); } catch (_) {}
                      }
                      scheduleScan();
                    }
                  }
                }
              });
              try { obs.observe(doc.documentElement || doc, { childList: true, subtree: true }); } catch (_) {}
            }
          } catch (_) {}
        })
    """.trimIndent()

    fun buildCssRewriterScript(): String = "${buildCssRewriterForTargetExpr()}(window);"
}
