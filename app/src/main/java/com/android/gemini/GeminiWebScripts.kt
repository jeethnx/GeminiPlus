package com.android.gemini

internal object GeminiWebScripts {

    /**
     * Tracks SPA history changes (for swipe-back gesture navigation) and extracts true
     * structural container background colors (never scrolled text, divider lines, code blocks,
     * or response cards) along with open sidebar bounds so Android system bars match the
     * background cleanly across phones, foldables, and tablets.
     */
    const val CORE_SYNC_SCRIPT: String = """
        (function() {
            if (!document.documentElement) return;
            function parseRgba(colorStr) {
                if (!colorStr || colorStr === 'transparent') return null;
                var m = colorStr.match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?\s*\)/i);
                if (!m) return null;
                var alpha = m[4] !== undefined ? parseFloat(m[4]) : 1;
                if (isNaN(alpha) || alpha <= 0.001) return null;
                return [parseInt(m[1], 10), parseInt(m[2], 10), parseInt(m[3], 10), Math.min(1, Math.max(0, alpha))];
            }

            function blendOver(fg, bg) {
                if (!fg) return bg;
                if (!bg) return [fg[0], fg[1], fg[2]];
                var a = fg[3] !== undefined ? fg[3] : 1;
                if (a >= 0.999) return [fg[0], fg[1], fg[2]];
                return [
                    Math.round(fg[0] * a + bg[0] * (1 - a)),
                    Math.round(fg[1] * a + bg[1] * (1 - a)),
                    Math.round(fg[2] * a + bg[2] * (1 - a))
                ];
            }

            function isVisibleEl(el) {
                if (!el || !el.isConnected) return false;
                var cs = window.getComputedStyle(el);
                if (cs.display === 'none' || cs.visibility === 'hidden') return false;
                var op = parseFloat(cs.opacity);
                if (!isNaN(op) && op <= 0.01) return false;
                var r = el.getBoundingClientRect();
                return r.width > 0.5 && r.height > 0.5;
            }

            function resolveStructuralPageBg() {
                // Start from outermost root background and layer structural shell containers only
                // (never conversation messages, cards, code blocks, dividers, or prompt pills).
                var rootFallbacks = [
                    document.documentElement,
                    document.body,
                    document.querySelector('chat-app'),
                    document.querySelector('bard-sidenav-container'),
                    document.querySelector('mat-sidenav-content'),
                    document.querySelector('main.chat-app')
                ];
                var base = null;
                for (var i = 0; i < rootFallbacks.length; i++) {
                    var el = rootFallbacks[i];
                    if (!el) continue;
                    var rgba = parseRgba(window.getComputedStyle(el).backgroundColor);
                    if (!rgba) continue;
                    if (rgba[3] >= 0.92) {
                        base = [rgba[0], rgba[1], rgba[2]];
                    } else if (base) {
                        base = blendOver(rgba, base);
                    }
                }
                if (!base) {
                    var isDark = false;
                    try {
                        isDark = (document.body && /dark[-_ ]theme/i.test(document.body.className)) ||
                            (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
                    } catch (_) {}
                    base = isDark ? [19, 19, 20] : [255, 255, 255];
                }
                return base;
            }

            function isIgnoredContentNode(el, isOverlay) {
                var tag = (el.tagName || '').toLowerCase();
                if (/^(p|span|a|h[1-6]|strong|em|b|i|u|s|small|label|code|pre|blockquote|li|ul|ol|dl|dt|dd|table|thead|tbody|tr|td|th|hr|svg|path|img|video|picture|canvas|mat-icon|button|input|textarea|select|option)$/.test(tag)) {
                    return true;
                }
                if (el.closest && el.closest('get-app-banner, .get-app-banner, .app-upsell-banner, mat-card, .mat-mdc-card, .code-block, .formatted-code-block-internal-container, message-content, model-response, user-query, user-query-content, .markdown, .response-content, .user-query-bubble-with-background, input-area-v2, rich-textarea')) {
                    return true;
                }
                if (!isOverlay && el.closest && el.closest('infinite-scroller, .chat-history, .conversation-container, response-container, [class*="card"], [class*="bubble"], [class*="pill"], [class*="chip"]')) {
                    return true;
                }
                return false;
            }

            function sampleEdgeBackgroundAt(x, y, baseBg, w, h) {
                var color = [baseBg[0], baseBg[1], baseBg[2]];
                var matchedBottomSheet = false;
                if (typeof document.elementsFromPoint !== 'function') {
                    return { rgb: color, bottomSheet: false };
                }
                var cx = Math.max(1, Math.min(w - 2, x));
                var cy = Math.max(1, Math.min(h - 2, y));
                var stack = document.elementsFromPoint(cx, cy);
                for (var i = stack.length - 1; i >= 0; i--) {
                    var el = stack[i];
                    if (!isVisibleEl(el) || el.classList.contains('gemini-plus-hidden')) continue;
                    // Sidebars are tracked as an independent horizontal split across [navStart..navEnd]
                    if (el.closest && el.closest('mat-sidenav, bard-sidenav, side-navigation-content')) continue;

                    var isBackdrop = !!(el.matches && el.matches('.mat-drawer-backdrop.mat-drawer-shown, .cdk-overlay-backdrop.cdk-overlay-backdrop-showing'));
                    var isOverlay = isBackdrop || !!(el.closest && el.closest(
                        '.cdk-overlay-container, .cdk-overlay-pane, mat-bottom-sheet-container, mat-dialog-container, [role="dialog"], [role="alertdialog"]'
                    ));

                    if (isIgnoredContentNode(el, isOverlay)) continue;

                    var cs = window.getComputedStyle(el);
                    var rgba = parseRgba(cs.backgroundColor);
                    if (!rgba) continue;

                    var r = el.getBoundingClientRect();
                    if (isBackdrop) {
                        if (r.width < w * 0.5 || r.height < h * 0.4) continue;
                    } else if (isOverlay) {
                        var isSheetOrDialog = !!(el.matches && el.matches('mat-bottom-sheet-container, mat-dialog-container, [role="dialog"], [role="alertdialog"]'));
                        if (!isSheetOrDialog && (r.width < w * 0.45 || r.height < 36)) continue;
                    } else {
                        if (r.width < w * 0.55 || r.height < 36) continue;
                    }

                    var op = parseFloat(cs.opacity);
                    var effAlpha = rgba[3] * (isNaN(op) ? 1 : Math.min(1, Math.max(0, op)));
                    if (effAlpha <= 0.015) continue;

                    color = blendOver([rgba[0], rgba[1], rgba[2], Math.min(1, effAlpha)], color);
                    if (y > h * 0.5 && el.closest && el.closest('mat-bottom-sheet-container')) {
                        matchedBottomSheet = true;
                    }
                }
                return { rgb: color, bottomSheet: matchedBottomSheet };
            }

            function resolveBackdropOverlay(selector) {
                var els = document.querySelectorAll(selector);
                for (var i = 0; i < els.length; i++) {
                    var el = els[i];
                    if (!isVisibleEl(el) || el.classList.contains('gemini-plus-hidden')) continue;
                    var cs = window.getComputedStyle(el);
                    var rgba = parseRgba(cs.backgroundColor);
                    if (!rgba) continue;
                    var op = parseFloat(cs.opacity);
                    var effAlpha = rgba[3] * (isNaN(op) ? 1 : op);
                    if (effAlpha > 0.02) {
                        return [rgba[0], rgba[1], rgba[2], Math.min(1, effAlpha)];
                    }
                }
                return null;
            }

            function resolveVisibleSidebar(baseBg, w) {
                var navSels = ['mat-sidenav', 'bard-sidenav', 'side-navigation-content'];
                for (var i = 0; i < navSels.length; i++) {
                    var nav = document.querySelector(navSels[i]);
                    if (!isVisibleEl(nav)) continue;
                    var r = nav.getBoundingClientRect();
                    var visibleLeft = Math.max(0, r.left);
                    var visibleRight = Math.min(w, r.right);
                    var visibleW = visibleRight - visibleLeft;
                    if (visibleW < 8) continue;

                    var bgRgba = parseRgba(window.getComputedStyle(nav).backgroundColor);
                    if (!bgRgba && navSels[i] !== 'side-navigation-content') {
                        var inner = nav.querySelector('side-navigation-content, .sidenav-with-history-container');
                        if (inner) bgRgba = parseRgba(window.getComputedStyle(inner).backgroundColor);
                    }
                    var navBg = bgRgba ? blendOver(bgRgba, baseBg) : baseBg;
                    return {
                        startFrac: Math.max(0, Math.min(1, visibleLeft / w)),
                        endFrac: Math.max(0, Math.min(1, visibleRight / w)),
                        bg: navBg
                    };
                }
                return null;
            }

            var lastEdgeSig = '';
            function reportVisualState(force) {
                if (!window.GeminiPlusBridge) return;
                if (window.GeminiPlusBridge.onVisualStateChanged) {
                    window.GeminiPlusBridge.onVisualStateChanged();
                }
                if (!window.GeminiPlusBridge.onEdgeColorsChanged) return;

                var w = Math.max(window.innerWidth || 0, 1);
                var h = Math.max(window.innerHeight || 0, 1);
                var pageBg = resolveStructuralPageBg();
                var navInfo = resolveVisibleSidebar(pageBg, w);
                var navStart = navInfo ? navInfo.startFrac : 0;
                var navEnd = navInfo ? navInfo.endFrac : 0;

                // Sample outside any left-docked/open sidebar so exposed page + overlay backgrounds
                // are measured accurately without letting sidebar surface bleed into the right side.
                var sampleX = (navInfo && navEnd > 0.05 && navEnd < 0.92)
                    ? Math.round(w * (navEnd + (1 - navEnd) * 0.5))
                    : Math.round(w * 0.5);

                var topSample = sampleEdgeBackgroundAt(sampleX, 3, pageBg, w, h);
                var bottomSample = sampleEdgeBackgroundAt(sampleX, h - 4, pageBg, w, h);
                var topRgb = topSample.rgb;
                var bottomRgb = bottomSample.rgb;
                var bottomMatchesSheet = bottomSample.bottomSheet;

                var navRgb = navInfo ? navInfo.bg : topRgb;
                var overlayScrim = resolveBackdropOverlay('.cdk-overlay-backdrop.cdk-overlay-backdrop-showing');
                if (overlayScrim && navInfo) {
                    navRgb = blendOver(overlayScrim, navRgb);
                }

                var sig = [
                    topRgb.join(','),
                    bottomRgb.join(','),
                    navRgb.join(','),
                    navStart.toFixed(3),
                    navEnd.toFixed(3),
                    bottomMatchesSheet ? '1' : '0'
                ].join('|');
                if (!force && sig === lastEdgeSig) return;
                lastEdgeSig = sig;
                window.GeminiPlusBridge.onEdgeColorsChanged(
                    topRgb[0], topRgb[1], topRgb[2],
                    bottomRgb[0], bottomRgb[1], bottomRgb[2],
                    navRgb[0], navRgb[1], navRgb[2],
                    navStart,
                    navEnd,
                    bottomMatchesSheet
                );
            }

            window.__geminiPlusSyncEdges = reportVisualState;

            if (window.__geminiPlusCoreInstalled) {
                reportVisualState(true);
                return;
            }
            window.__geminiPlusCoreInstalled = true;

            function notifyHistoryChanged() {
                if (window.GeminiPlusBridge && window.GeminiPlusBridge.onHistoryChanged) {
                    window.GeminiPlusBridge.onHistoryChanged();
                }
                setTimeout(function() { reportVisualState(true); }, 120);
            }

            var origPushState = history.pushState;
            history.pushState = function() {
                var ret = origPushState.apply(this, arguments);
                notifyHistoryChanged();
                return ret;
            };

            var origReplaceState = history.replaceState;
            history.replaceState = function() {
                var ret = origReplaceState.apply(this, arguments);
                notifyHistoryChanged();
                return ret;
            };

            function isEditingTarget(node) {
                var el = node && node.nodeType === 1 ? node : (node ? node.parentElement : null);
                return !!(el && el.closest && el.closest(
                    'rich-textarea, input-area-v2, input, textarea, [contenteditable="true"]'
                ));
            }

            var syncTimer = null;
            var pendingForce = false;
            function scheduleSync(force) {
                if (force) pendingForce = true;
                if (syncTimer) return;
                syncTimer = setTimeout(function() {
                    var f = pendingForce;
                    pendingForce = false;
                    syncTimer = null;
                    reportVisualState(f);
                }, 90);
            }

            window.addEventListener('popstate', notifyHistoryChanged);
            window.addEventListener('hashchange', notifyHistoryChanged);
            window.addEventListener('resize', function() { scheduleSync(true); });
            window.addEventListener('transitionend', function() { scheduleSync(false); }, true);
            document.addEventListener('scroll', function() { scheduleSync(false); }, { capture: true, passive: true });

            var observer = new MutationObserver(function(mutations) {
                var hasNonEditorMutation = false;
                for (var i = 0; i < mutations.length; i++) {
                    if (!isEditingTarget(mutations[i].target)) {
                        hasNonEditorMutation = true;
                        break;
                    }
                }
                if (hasNonEditorMutation) scheduleSync(false);
            });
            observer.observe(document.documentElement, {
                attributes: true,
                attributeFilter: ['class', 'style', 'data-theme', 'theme', 'aria-hidden'],
                childList: true,
                subtree: true
            });

            reportVisualState(true);
            setTimeout(function() { reportVisualState(true); }, 250);
            setTimeout(function() { reportVisualState(true); }, 700);
        })();
    """

    /**
     * Suppresses "Get the Gemini app", "Download app", and "Open in app" buttons, banners,
     * and popups as well as unsolicited feedback/survey popups on gemini.google.com without
     * touching conversation messages or navigation menus.
     */
    const val SUPPRESS_APP_UPSELLS_SCRIPT: String = """
        (function() {
            if (!document.documentElement) return;
            if (!document.getElementById('gemini-plus-upsell-guard')) {
                var style = document.createElement('style');
                style.id = 'gemini-plus-upsell-guard';
                style.textContent = [
                    'a[href*="play.google.com/store/apps"],',
                    'a[href*="market://"],',
                    'a[href*="app.goo.gl"],',
                    'a[href*="gemini.google.com/download"],',
                    'a[href*="g.co/gemini/app"],',
                    'mobile-app-banner,',
                    'get-app-banner,',
                    '.get-app-banner,',
                    '.app-upsell-banner,',
                    '[data-test-id="get-app-banner"],',
                    'app-download-banner,',
                    'open-in-app-banner,',
                    'smart-app-banner,',
                    'hats-survey,',
                    'google-hats,',
                    'survey-container,',
                    'feedback-banner,',
                    'feedback-prompt,',
                    '[id^="hats-"],',
                    '[id^="hats_"],',
                    '[class^="hats-"],',
                    '[class*=" hats-"],',
                    '[data-test-id*="app-download"],',
                    '[data-test-id*="get-app"],',
                    '[data-test-id*="open-in-app"],',
                    '[data-test-id*="feedback-banner"],',
                    '[data-test-id*="feedback-prompt"],',
                    '[data-test-id*="feedback-dialog"],',
                    '[data-test-id*="survey"],',
                    '[class*="app-download-banner"],',
                    '[class*="mobile-app-banner"],',
                    '[class*="open-in-app-banner"],',
                    '[class*="survey-banner"],',
                    '[class*="feedback-banner"],',
                    '[class*="feedback-popup"],',
                    '[class*="feedback-prompt"],',
                    'iframe[src*="hats.google"],',
                    'iframe[src*="/hats/"],',
                    'iframe[src*="feedback.googleusercontent.com"],',
                    'iframe[src*="userfeedback"],',
                    '.gemini-plus-hidden { display: none !important; visibility: hidden !important; pointer-events: none !important; }'
                ].join('\n');
                (document.head || document.documentElement).appendChild(style);
            }

            if (window.__geminiPlusUpsellGuardInstalled) {
                if (typeof window.__geminiPlusSweepUpsells === 'function') {
                    window.__geminiPlusSweepUpsells();
                }
                return;
            }
            window.__geminiPlusUpsellGuardInstalled = true;

            var upsellButtonRegex = /^(get|download|open|use|try|install|switch to|continue in)\s+(the\s+)?(gemini\s+)?app(\s+now)?$/i;
            var upsellPhraseRegex = /(get the gemini app|download the gemini app|open in (the )?gemini app|continue in (the )?gemini app|use the gemini app|switch to the gemini app|better in the gemini app|chat with gemini in an app|now available on google play|get the app|download the app|open in app)/i;
            var feedbackPhraseRegex = /(how satisfied are you|how would you rate|rate your experience|rate gemini|help (us )?improve gemini|help make gemini better|share (your )?feedback|give (us )?(your )?feedback|we'?d love your feedback|we value your feedback|tell us what you think|tell us about your experience|take a (quick |short )?survey|quick survey|send feedback to google|provide additional feedback|additional feedback|submit feedback|feedback submitted|thank you for your feedback|thanks for your feedback|your feedback helps)/i;
            var dismissButtonRegex = /^(continue (on|in) (the )?web|stay on (the )?web|use (the )?web|not now|no,? thanks|dismiss|maybe later|skip( survey)?|not interested|close)$/i;

            function isInsideConversation(el) {
                return !!(el && el.closest && el.closest(
                    'message-content, model-response, user-query, .markdown, .response-content, .conversation-container p, .conversation-container li, input-area-v2, rich-textarea'
                ));
            }

            function isInsideMenuOrNav(el) {
                return !!(el && el.closest && el.closest(
                    'bard-sidenav, mat-sidenav, side-navigation-content, [role="menu"], [role="menuitem"], [role="listbox"], mat-menu-panel, .mat-mdc-menu-panel, mat-action-list, .mobile-settings-and-help-menu, [aria-label="Settings" i]'
                ));
            }

            function isBlockedHref(href) {
                if (!href) return false;
                var h = href.toLowerCase();
                return h.indexOf('play.google.com/store/apps') !== -1 ||
                    h.indexOf('market://') === 0 ||
                    h.indexOf('app.goo.gl') !== -1 ||
                    h.indexOf('gemini.google.com/download') !== -1 ||
                    h.indexOf('g.co/gemini/app') !== -1 ||
                    (h.indexOf('intent://') === 0 && (h.indexOf('com.google.android.apps.bard') !== -1 || h.indexOf('com.android.vending') !== -1));
            }

            function hideEl(el) {
                if (!el || el.classList.contains('gemini-plus-hidden')) return;
                el.classList.add('gemini-plus-hidden');
            }

            function isShortFeedbackContainer(el, text) {
                if (!text || text.length > 260) return false;
                var tag = (el.tagName || '').toLowerCase();
                if (tag === 'button' || tag === 'a') return false;
                if (/settings|privacy|activity|extensions|delete chat|share chat|sign in|personal context|usage limits|gems|public links|theme/i.test(text)) return false;
                var aria = (el.getAttribute && (el.getAttribute('aria-label') || '')) || '';
                var cls = typeof el.className === 'string' ? el.className : '';
                var testId = (el.getAttribute && (el.getAttribute('data-test-id') || '')) || '';
                var looksLikeFeedbackAttr = /feedback|survey|hats/i.test(aria + ' ' + cls + ' ' + testId + ' ' + tag);
                return looksLikeFeedbackAttr && /feedback|survey|rate|satisfied|improve/i.test(text);
            }

            function dismissOrHideOverlay(overlay) {
                var buttons = overlay.querySelectorAll('button, a, [role="button"]');
                var dismissed = false;
                for (var b = 0; b < buttons.length; b++) {
                    var btnText = (buttons[b].innerText || buttons[b].getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                    if (dismissButtonRegex.test(btnText)) {
                        buttons[b].click();
                        dismissed = true;
                        break;
                    }
                }
                if (!dismissed) {
                    var pane = overlay.closest('.cdk-overlay-pane') || overlay;
                    hideEl(pane);
                    var container = pane.closest('.cdk-overlay-container');
                    if (container) {
                        var backdrops = container.querySelectorAll('.cdk-overlay-backdrop');
                        for (var k = 0; k < backdrops.length; k++) {
                            hideEl(backdrops[k]);
                        }
                    }
                    if (document.body) document.body.style.overflow = '';
                    document.documentElement.style.overflow = '';
                } else {
                    setTimeout(function() {
                        if (document.body && document.body.contains(overlay)) {
                            var r = overlay.getBoundingClientRect();
                            if (r.width > 0 && r.height > 0) {
                                var pane = overlay.closest('.cdk-overlay-pane') || overlay;
                                hideEl(pane);
                            }
                        }
                    }, 220);
                }
            }

            function sweepUpsells() {
                var dialogs = document.querySelectorAll(
                    '[role="dialog"], [role="alertdialog"], mat-dialog-container, mat-bottom-sheet-container, mat-snack-bar-container, simple-snack-bar, .cdk-overlay-pane, [role="complementary"], [role="banner"], [class*="survey"], [class*="feedback-banner"], [class*="feedback-popup"], [class*="feedback-prompt"], [data-test-id*="feedback-banner"], [data-test-id*="feedback-prompt"], [data-test-id*="feedback-dialog"], [data-test-id*="survey"]'
                );
                for (var d = 0; d < dialogs.length; d++) {
                    var dialog = dialogs[d];
                    if (dialog.classList.contains('gemini-plus-hidden')) continue;
                    if (dialog.matches && dialog.matches('button, a, [role="button"], [role="menuitem"]')) continue;
                    if (isInsideConversation(dialog) || isInsideMenuOrNav(dialog)) continue;
                    if (dialog.getAttribute && /^settings$/i.test((dialog.getAttribute('aria-label') || '').trim())) continue;
                    if (dialog.querySelector && dialog.querySelector('[role="menu"], [role="listbox"], mat-menu-panel, .mat-mdc-menu-panel, mat-action-list, .mobile-settings-and-help-menu, [aria-label="Settings" i]')) continue;

                    if (dialog.querySelector && dialog.querySelector('iframe[src*="hats.google"], iframe[src*="/hats/"], iframe[src*="feedback.googleusercontent.com"], iframe[src*="userfeedback"]')) {
                        hideEl(dialog.closest('.cdk-overlay-pane') || dialog);
                        continue;
                    }

                    var dialogText = (dialog.innerText || '').replace(/\s+/g, ' ').trim();
                    if (!dialogText || dialogText.length > 600) continue;

                    var matchesUpsell = upsellPhraseRegex.test(dialogText);
                    var matchesFeedback = feedbackPhraseRegex.test(dialogText) || isShortFeedbackContainer(dialog, dialogText);
                    if (!matchesUpsell && !matchesFeedback) continue;

                    dismissOrHideOverlay(dialog);
                }

                var controls = document.querySelectorAll('a, button, [role="button"], [role="link"]');
                for (var i = 0; i < controls.length; i++) {
                    var el = controls[i];
                    if (el.classList.contains('gemini-plus-hidden') || isInsideConversation(el) || isInsideMenuOrNav(el)) continue;

                    var href = el.getAttribute('href') || '';
                    var label = (el.innerText || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();

                    if (isBlockedHref(href) || upsellButtonRegex.test(label) || (label.length < 48 && upsellPhraseRegex.test(label))) {
                        var banner = el.closest('[class*="banner"], [class*="upsell"], [class*="promo"], [role="banner"]');
                        if (banner && !isInsideConversation(banner) && (banner.innerText || '').length < 220 && upsellPhraseRegex.test(banner.innerText || '')) {
                            hideEl(banner);
                        } else {
                            hideEl(el);
                        }
                    }
                }
            }

            window.__geminiPlusSweepUpsells = sweepUpsells;

            document.addEventListener('click', function(e) {
                var target = e.target && e.target.closest ? e.target.closest('a, button, [role="button"]') : null;
                if (!target || target.id === 'gemini-plus-open-browser-btn' || isInsideConversation(target)) return;
                var href = target.getAttribute('href') || '';
                var label = (target.innerText || target.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                if (isBlockedHref(href) || upsellButtonRegex.test(label)) {
                    e.preventDefault();
                    e.stopPropagation();
                    hideEl(target);
                }
            }, true);

            var sweepTimer = null;
            var observer = new MutationObserver(function(mutations) {
                var hasNonEditorMutation = false;
                for (var i = 0; i < mutations.length; i++) {
                    var t = mutations[i].target;
                    var el = t && t.nodeType === 1 ? t : (t ? t.parentElement : null);
                    if (!el || !el.closest || !el.closest('rich-textarea, input-area-v2, input, textarea, [contenteditable="true"]')) {
                        hasNonEditorMutation = true;
                        break;
                    }
                }
                if (!hasNonEditorMutation || sweepTimer) return;
                sweepTimer = setTimeout(function() {
                    sweepTimer = null;
                    sweepUpsells();
                }, 120);
            });
            observer.observe(document.documentElement, { childList: true, subtree: true });

            sweepUpsells();
            setTimeout(sweepUpsells, 500);
            setTimeout(sweepUpsells, 1500);
        })();
    """

    /**
     * Enhances Gemini web UI with Gemini+ branding & controls:
     * 1. Places a native-styled Refresh button next to the Search icon in the sidebar header
     *    matching the exact style & alignment of the close (X) and search buttons.
     * 2. Adds a slim, non-bold "PLUS" in the same font next to the "Gemini" title.
     * 3. Replaces the Gemini spark icon on every new chat greeting with the matching Gemini+
     *    logo spark (4-color Gemini spark + thick, bold, pill-shaped white '+' under the blue tip).
     */
    const val GEMINI_PLUS_UI_ENHANCEMENTS_SCRIPT: String = """
        (function() {
            if (!document.documentElement) return;
            if (!document.getElementById('gemini-plus-ui-style')) {
                var style = document.createElement('style');
                style.id = 'gemini-plus-ui-style';
                style.textContent = [
                    '#gemini-plus-refresh-btn {',
                    '  display: inline-flex !important;',
                    '  align-items: center !important;',
                    '  justify-content: center !important;',
                    '  border: none !important;',
                    '  outline: none !important;',
                    '  background: transparent !important;',
                    '  border-radius: 50% !important;',
                    '  padding: 0 !important;',
                    '  cursor: pointer !important;',
                    '  flex-shrink: 0 !important;',
                    '  visibility: visible !important;',
                    '  opacity: 1 !important;',
                    '  -webkit-tap-highlight-color: transparent;',
                    '  transition: background-color 150ms ease;',
                    '}',
                    '#gemini-plus-refresh-btn:active {',
                    '  background-color: rgba(128, 128, 128, 0.20) !important;',
                    '}',
                    '#gemini-plus-refresh-btn svg {',
                    '  width: 28px;',
                    '  height: 28px;',
                    '  display: block;',
                    '  transition: transform 450ms ease;',
                    '}',
                    '#gemini-plus-refresh-btn.gp-spinning svg {',
                    '  transform: rotate(360deg);',
                    '}',
                    '.gemini-plus-wordmark-badge {',
                    '  font-family: inherit !important;',
                    '  font-weight: 300 !important;',
                    '  font-variation-settings: "wght" 300 !important;',
                    '  font-size: 0.78em !important;',
                    '  letter-spacing: 0.03em !important;',
                    '  margin-left: 0 !important;',
                    '  opacity: 0.88 !important;',
                    '  line-height: 1 !important;',
                    '  vertical-align: baseline !important;',
                    '  display: inline-block !important;',
                    '  pointer-events: none !important;',
                    '  user-select: none !important;',
                    '}',
                    '.gemini-plus-greeting-mark {',
                    '  display: inline-block !important;',
                    '  vertical-align: middle !important;',
                    '  flex-shrink: 0 !important;',
                    '  pointer-events: none !important;',
                    '}',
                    '.gemini-plus-spark-hidden {',
                    '  display: none !important;',
                    '  visibility: hidden !important;',
                    '}',
                    '.gemini-plus-hide-before::before {',
                    '  display: none !important;',
                    '  content: none !important;',
                    '  background-image: none !important;',
                    '}',
                    '.gemini-plus-hidden {',
                    '  display: none !important;',
                    '  visibility: hidden !important;',
                    '  pointer-events: none !important;',
                    '}',
                    '#gemini-plus-open-browser-btn {',
                    '  cursor: pointer !important;',
                    '  -webkit-tap-highlight-color: transparent;',
                    '}',
                    '#gemini-plus-open-browser-btn .gem-button-content {',
                    '  display: inline-flex;',
                    '  align-items: center;',
                    '  justify-content: center;',
                    '  gap: 8px;',
                    '}',
                    '#gemini-plus-open-browser-btn .gp-open-browser-icon {',
                    '  display: inline-flex !important;',
                    '  align-items: center !important;',
                    '  justify-content: center !important;',
                    '  width: 20px;',
                    '  height: 20px;',
                    '  flex-shrink: 0;',
                    '}',
                    '#gemini-plus-open-browser-btn .gp-open-browser-icon svg {',
                    '  width: 20px;',
                    '  height: 20px;',
                    '  display: block;',
                    '}',
                    '.gp-footer-stack {',
                    '  display: flex !important;',
                    '  flex-direction: column !important;',
                    '  align-items: stretch !important;',
                    '  gap: 6px !important;',
                    '  height: auto !important;',
                    '  min-height: 0 !important;',
                    '}',
                    '#gemini-plus-open-browser-btn.gp-open-browser-standalone:not(.gp-rail-compact) {',
                    '  display: flex !important;',
                    '  align-items: center !important;',
                    '  justify-content: center !important;',
                    '  width: 100% !important;',
                    '  max-width: 100% !important;',
                    '  box-sizing: border-box !important;',
                    '  height: 36px !important;',
                    '  min-height: 36px !important;',
                    '  margin: 0 !important;',
                    '  padding: 0 14px !important;',
                    '  border: none !important;',
                    '  outline: none !important;',
                    '  border-radius: 18px !important;',
                    '  background: var(--gem-sys-color--surface-container, rgba(128, 128, 128, 0.14)) !important;',
                    '  color: var(--gem-sys-color--on-surface, inherit) !important;',
                    '  font-family: inherit !important;',
                    '  font-size: 14px !important;',
                    '  font-weight: 500 !important;',
                    '  line-height: 1 !important;',
                    '  flex-shrink: 0 !important;',
                    '}',
                    '#gemini-plus-open-browser-btn.gp-rail-compact {',
                    '  min-width: 0 !important;',
                    '  width: 32px !important;',
                    '  height: 32px !important;',
                    '  min-height: 32px !important;',
                    '  padding: 0 !important;',
                    '  margin: 0 auto !important;',
                    '  align-self: center !important;',
                    '  border: none !important;',
                    '  outline: none !important;',
                    '  border-radius: 50% !important;',
                    '  background: transparent !important;',
                    '  display: inline-flex !important;',
                    '  align-items: center !important;',
                    '  justify-content: center !important;',
                    '  flex-shrink: 0 !important;',
                    '}',
                    '#gemini-plus-open-browser-btn.gp-rail-compact:active {',
                    '  background-color: rgba(128, 128, 128, 0.20) !important;',
                    '}',
                    '#gemini-plus-open-browser-btn.gp-rail-compact .gp-open-browser-label {',
                    '  display: none !important;',
                    '}',
                    '#gemini-plus-open-browser-btn.gp-rail-compact .gem-button-icon-container {',
                    '  margin: 0 !important;',
                    '}',
                    '.mavatar-footer-row.collapsed {',
                    '  height: auto !important;',
                    '  min-height: 40px !important;',
                    '  flex-direction: column !important;',
                    '  align-items: center !important;',
                    '  justify-content: center !important;',
                    '  gap: 6px !important;',
                    '}'
                ].join('\n');
                (document.head || document.documentElement).appendChild(style);
            }

            var SVG_NS = 'http://www.w3.org/2000/svg';
            function svgEl(tag, attrs, children) {
                var el = document.createElementNS(SVG_NS, tag);
                if (attrs) {
                    for (var k in attrs) {
                        if (Object.prototype.hasOwnProperty.call(attrs, k)) {
                            el.setAttribute(k, String(attrs[k]));
                        }
                    }
                }
                if (children) {
                    for (var i = 0; i < children.length; i++) {
                        if (children[i]) el.appendChild(children[i]);
                    }
                }
                return el;
            }

            function buildGeminiPlusLogoDataUri(sizePx, plusColor) {
                var svgMarkup =
                    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="22 22 60 60" width="' + sizePx + '" height="' + sizePx + '">' +
                      '<defs>' +
                        '<clipPath id="gp_clip">' +
                          '<path d="M48.68,26.90 Q49.50,24.10 50.32,26.90 C54.42,40.78 59.22,45.58 73.10,49.68 Q75.90,50.50 73.10,51.32 C59.22,55.42 54.42,60.22 50.32,74.10 Q49.50,76.90 48.68,74.10 C44.58,60.22 39.78,55.42 25.90,51.32 Q23.10,50.50 25.90,49.68 C39.78,45.58 44.58,40.78 48.68,26.90 Z"/>' +
                        '</clipPath>' +
                        '<linearGradient id="gp_blue" x1="30" y1="50.5" x2="75" y2="50.5" gradientUnits="userSpaceOnUse">' +
                          '<stop offset="0%" stop-color="#4285F4"/>' +
                          '<stop offset="100%" stop-color="#3186FF"/>' +
                        '</linearGradient>' +
                        '<radialGradient id="gp_red" cx="48.5" cy="28" r="26" gradientUnits="userSpaceOnUse">' +
                          '<stop offset="0%" stop-color="#EA4335"/>' +
                          '<stop offset="48%" stop-color="#EA4335"/>' +
                          '<stop offset="100%" stop-color="#EA4335" stop-opacity="0"/>' +
                        '</radialGradient>' +
                        '<radialGradient id="gp_green" cx="48.5" cy="73" r="26" gradientUnits="userSpaceOnUse">' +
                          '<stop offset="0%" stop-color="#34A853"/>' +
                          '<stop offset="48%" stop-color="#34A853"/>' +
                          '<stop offset="100%" stop-color="#34A853" stop-opacity="0"/>' +
                        '</radialGradient>' +
                        '<radialGradient id="gp_yellow" cx="26.5" cy="50.5" r="23.5" gradientUnits="userSpaceOnUse">' +
                          '<stop offset="0%" stop-color="#FBBC04"/>' +
                          '<stop offset="52%" stop-color="#FBBC04"/>' +
                          '<stop offset="100%" stop-color="#FBBC04" stop-opacity="0"/>' +
                        '</radialGradient>' +
                      '</defs>' +
                      '<g clip-path="url(#gp_clip)">' +
                        '<rect x="20" y="20" width="60" height="60" fill="url(#gp_blue)"/>' +
                        '<rect x="20" y="20" width="60" height="60" fill="url(#gp_red)"/>' +
                        '<rect x="20" y="20" width="60" height="60" fill="url(#gp_green)"/>' +
                        '<rect x="20" y="20" width="60" height="60" fill="url(#gp_yellow)"/>' +
                      '</g>' +
                      '<path fill="' + plusColor + '" d="M63.4,65.3 H75.6 A3.2,3.2 0 0,1 75.6,71.7 H63.4 A3.2,3.2 0 0,1 63.4,65.3 Z"/>' +
                      '<path fill="' + plusColor + '" d="M66.3,62.4 A3.2,3.2 0 0,1 72.7,62.4 V74.6 A3.2,3.2 0 0,1 66.3,74.6 Z"/>' +
                    '</svg>';
                return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svgMarkup);
            }

            var uidCounter = 0;
            function createInlineFallbackSvg(sizePx, plusColor) {
                uidCounter += 1;
                var uid = 'gp' + uidCounter;
                // Resolve SVG url(#...) against current document URL so <base href> never breaks gradients/clipPath
                var docBase = (window.location.href || '').split('#')[0];
                var svg = svgEl('svg', {
                    viewBox: '22 22 60 60',
                    width: sizePx,
                    height: sizePx,
                    'aria-hidden': 'true'
                }, [
                    svgEl('defs', null, [
                        svgEl('clipPath', { id: uid + '_clip' }, [
                            svgEl('path', {
                                d: 'M48.68,26.90 Q49.50,24.10 50.32,26.90 C54.42,40.78 59.22,45.58 73.10,49.68 Q75.90,50.50 73.10,51.32 C59.22,55.42 54.42,60.22 50.32,74.10 Q49.50,76.90 48.68,74.10 C44.58,60.22 39.78,55.42 25.90,51.32 Q23.10,50.50 25.90,49.68 C39.78,45.58 44.58,40.78 48.68,26.90 Z'
                            })
                        ]),
                        svgEl('linearGradient', {
                            id: uid + '_blue',
                            x1: '30', y1: '50.5', x2: '75', y2: '50.5',
                            gradientUnits: 'userSpaceOnUse'
                        }, [
                            svgEl('stop', { offset: '0%', 'stop-color': '#4285F4' }),
                            svgEl('stop', { offset: '100%', 'stop-color': '#3186FF' })
                        ]),
                        svgEl('radialGradient', {
                            id: uid + '_red',
                            cx: '48.5', cy: '28', r: '26',
                            gradientUnits: 'userSpaceOnUse'
                        }, [
                            svgEl('stop', { offset: '0%', 'stop-color': '#EA4335' }),
                            svgEl('stop', { offset: '48%', 'stop-color': '#EA4335' }),
                            svgEl('stop', { offset: '100%', 'stop-color': '#EA4335', 'stop-opacity': '0' })
                        ]),
                        svgEl('radialGradient', {
                            id: uid + '_green',
                            cx: '48.5', cy: '73', r: '26',
                            gradientUnits: 'userSpaceOnUse'
                        }, [
                            svgEl('stop', { offset: '0%', 'stop-color': '#34A853' }),
                            svgEl('stop', { offset: '48%', 'stop-color': '#34A853' }),
                            svgEl('stop', { offset: '100%', 'stop-color': '#34A853', 'stop-opacity': '0' })
                        ]),
                        svgEl('radialGradient', {
                            id: uid + '_yellow',
                            cx: '26.5', cy: '50.5', r: '23.5',
                            gradientUnits: 'userSpaceOnUse'
                        }, [
                            svgEl('stop', { offset: '0%', 'stop-color': '#FBBC04' }),
                            svgEl('stop', { offset: '52%', 'stop-color': '#FBBC04' }),
                            svgEl('stop', { offset: '100%', 'stop-color': '#FBBC04', 'stop-opacity': '0' })
                        ])
                    ]),
                    svgEl('g', { 'clip-path': 'url(' + docBase + '#' + uid + '_clip)' }, [
                        svgEl('rect', { x: '20', y: '20', width: '60', height: '60', fill: 'url(' + docBase + '#' + uid + '_blue)' }),
                        svgEl('rect', { x: '20', y: '20', width: '60', height: '60', fill: 'url(' + docBase + '#' + uid + '_red)' }),
                        svgEl('rect', { x: '20', y: '20', width: '60', height: '60', fill: 'url(' + docBase + '#' + uid + '_green)' }),
                        svgEl('rect', { x: '20', y: '20', width: '60', height: '60', fill: 'url(' + docBase + '#' + uid + '_yellow)' })
                    ]),
                    svgEl('path', {
                        'class': 'gp-plus-arm',
                        fill: plusColor,
                        d: 'M63.4,65.3 H75.6 A3.2,3.2 0 0,1 75.6,71.7 H63.4 A3.2,3.2 0 0,1 63.4,65.3 Z'
                    }),
                    svgEl('path', {
                        'class': 'gp-plus-arm',
                        fill: plusColor,
                        d: 'M66.3,62.4 A3.2,3.2 0 0,1 72.7,62.4 V74.6 A3.2,3.2 0 0,1 66.3,74.6 Z'
                    })
                ]);
                svg.style.display = 'block';
                svg.style.width = '100%';
                svg.style.height = '100%';
                return svg;
            }

            function createGeminiPlusLogoSvg(sizePx, isLightTheme) {
                var plusColor = isLightTheme ? '#1F1F1F' : '#FFFFFF';
                var wrapper = document.createElement('span');
                wrapper.className = 'gemini-plus-greeting-mark';
                wrapper.setAttribute('data-gp-size', String(sizePx));
                wrapper.setAttribute('data-gp-light', isLightTheme ? '1' : '0');
                wrapper.style.width = sizePx + 'px';
                wrapper.style.height = sizePx + 'px';

                // Prefer data:image/svg+xml <img> (completely isolated from <base href> & page CSS),
                // falling back to <base>-aware inline SVG if CSP blocks data: URLs.
                var img = document.createElement('img');
                img.alt = '';
                img.setAttribute('aria-hidden', 'true');
                img.style.display = 'block';
                img.style.width = '100%';
                img.style.height = '100%';
                img.style.objectFit = 'contain';
                img.src = buildGeminiPlusLogoDataUri(sizePx, plusColor);
                img.addEventListener('error', function() {
                    if (wrapper.getAttribute('data-gp-fallback') === '1') return;
                    wrapper.setAttribute('data-gp-fallback', '1');
                    img.style.display = 'none';
                    wrapper.appendChild(createInlineFallbackSvg(sizePx, plusColor));
                });
                wrapper.appendChild(img);
                return wrapper;
            }

            function isPageLightTheme() {
                var candidates = [
                    document.querySelector('chat-app'),
                    document.body,
                    document.documentElement
                ];
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    if (!el) continue;
                    var bg = window.getComputedStyle(el).backgroundColor || '';
                    var m = bg.match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?\s*\)/i);
                    if (!m) continue;
                    var alpha = m[4] !== undefined ? parseFloat(m[4]) : 1;
                    if (isNaN(alpha) || alpha < 0.05) continue;
                    var lum = (0.299 * parseInt(m[1], 10) + 0.587 * parseInt(m[2], 10) + 0.114 * parseInt(m[3], 10)) / 255;
                    return lum > 0.55;
                }
                if (document.body && /dark[-_ ]theme/i.test(document.body.className)) return false;
                if (document.body && /light[-_ ]theme/i.test(document.body.className)) return true;
                return !(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
            }

            function isTransparentColor(colorStr) {
                if (!colorStr || colorStr === 'transparent') return true;
                var m = colorStr.match(/rgba\(\s*\d+\s*,\s*\d+\s*,\s*\d+\s*,\s*([0-9.]+)\s*\)/i);
                return !!(m && parseFloat(m[1]) < 0.15);
            }

            function findActiveNavRoot() {
                var navRoots = document.querySelectorAll(
                    'side-navigation-content, bard-sidenav, mat-sidenav, .sidenav-with-history-container'
                );
                var fallback = null;
                for (var r = 0; r < navRoots.length; r++) {
                    var root = navRoots[r];
                    if (!root || !root.isConnected) continue;
                    var cs = window.getComputedStyle(root);
                    if (cs.display === 'none') continue;
                    var rect = root.getBoundingClientRect();
                    if (rect.width > 0 && rect.height > 0 && cs.visibility !== 'hidden') {
                        return root;
                    }
                    if (!fallback && rect.width > 0) {
                        fallback = root;
                    }
                }
                return fallback;
            }

            // 1. Sidebar Refresh button next to the Search icon (or Close icon when signed out)
            function findSidebarHeaderAnchor(activeNav) {
                var roots = activeNav ? [activeNav] : document.querySelectorAll(
                    'bard-sidenav, mat-sidenav, side-navigation-content, [role="navigation"], nav, .sidenav-with-history-container'
                );
                for (var r = 0; r < roots.length; r++) {
                    var root = roots[r];
                    var direct = root.querySelector(
                        'button[data-test-id*="search"], a[data-test-id*="search"], button[aria-label*="Search" i], [role="button"][aria-label*="Search" i]'
                    );
                    if (direct && window.getComputedStyle(direct).display !== 'none') {
                        return { el: direct, isSearch: true };
                    }

                    var buttons = root.querySelectorAll('button, [role="button"]');
                    for (var i = 0; i < buttons.length; i++) {
                        var b = buttons[i];
                        if (b.id === 'gemini-plus-refresh-btn' || b.id === 'gemini-plus-open-browser-btn') continue;
                        var rect = b.getBoundingClientRect();
                        if (rect.top > 160 || rect.width <= 0) continue;
                        var iconText = (b.innerText || '').trim().toLowerCase();
                        var label = (b.getAttribute('aria-label') || '').toLowerCase();
                        if (iconText === 'search' || label.indexOf('search') !== -1) {
                            return { el: b, isSearch: true };
                        }
                    }
                }
                // Fallback for signed-out or searchless expanded sidebar: place next to Close sidebar
                for (var r2 = 0; r2 < roots.length; r2++) {
                    var closeBtns = roots[r2].querySelectorAll(
                        'button[aria-label*="Close sidebar" i], button[aria-label*="Close" i], [data-test-id*="close"]'
                    );
                    for (var k = 0; k < closeBtns.length; k++) {
                        var cb = closeBtns[k];
                        var cRect = cb.getBoundingClientRect();
                        if (cRect.width > 0 && cRect.height > 0 && cRect.top >= 0 && cRect.top < 140) {
                            return { el: cb, isSearch: false };
                        }
                    }
                }
                return null;
            }

            function setStyleIfChanged(el, prop, val) {
                if (el && el.style && el.style[prop] !== val) {
                    el.style[prop] = val;
                }
            }

            function syncRefreshButtonLayout(btn, anchorEl, isSearchAnchor, parent, activeNav) {
                var navRoot = activeNav || anchorEl.closest(
                    'bard-sidenav, mat-sidenav, side-navigation-content, [role="navigation"], nav, .sidenav-with-history-container'
                );
                var navWidth = navRoot ? navRoot.getBoundingClientRect().width : window.innerWidth;
                var container = navRoot ? (navRoot.querySelector('.sidenav-with-history-container') || navRoot) : null;
                var isCollapsedClass = !!(
                    (navRoot && navRoot.classList && navRoot.classList.contains('collapsed')) ||
                    (container && container.classList && container.classList.contains('collapsed'))
                );
                var anchorRect = anchorEl.getBoundingClientRect();
                if (isCollapsedClass || (navRoot && navWidth > 0 && navWidth < 180) || anchorRect.width <= 0) {
                    btn.style.setProperty('display', 'none', 'important');
                    setStyleIfChanged(anchorEl, 'width', '');
                    setStyleIfChanged(anchorEl, 'minWidth', '');
                    setStyleIfChanged(anchorEl, 'padding', '');
                    setStyleIfChanged(anchorEl, 'marginLeft', '');
                    setStyleIfChanged(anchorEl, 'marginRight', '');
                    return;
                }
                btn.style.removeProperty('display');

                var anchorCs = window.getComputedStyle(anchorEl);
                var iconEl = anchorEl.querySelector('mat-icon') || anchorEl.querySelector('svg') || anchorEl;
                var iconColor = window.getComputedStyle(iconEl).color;
                if (isTransparentColor(iconColor)) {
                    iconColor = isPageLightTheme() ? '#444746' : '#E3E3E3';
                }
                var rawH = Math.round(anchorRect.height) || parseFloat(anchorCs.height) || 40;
                var btnH = Math.max(rawH, 36);

                setStyleIfChanged(btn, 'color', iconColor);
                setStyleIfChanged(btn, 'width', '38px');
                setStyleIfChanged(btn, 'height', btnH + 'px');
                setStyleIfChanged(btn, 'minWidth', '38px');
                setStyleIfChanged(btn, 'marginTop', anchorCs.marginTop);
                setStyleIfChanged(btn, 'marginBottom', anchorCs.marginBottom);
                setStyleIfChanged(btn, 'alignSelf', 'center');
                setStyleIfChanged(btn, 'verticalAlign', 'middle');
                setStyleIfChanged(btn, 'marginRight', '6px');

                if (isSearchAnchor) {
                    setStyleIfChanged(anchorEl, 'width', '38px');
                    setStyleIfChanged(anchorEl, 'minWidth', '38px');
                    setStyleIfChanged(anchorEl, 'padding', '0px');
                    setStyleIfChanged(anchorEl, 'marginLeft', '0px');
                    setStyleIfChanged(anchorEl, 'marginRight', '0px');

                    var closeBtn = parent.querySelector('button[aria-label*="Close" i], [data-test-id*="close"]');
                    if (!closeBtn && parent.parentElement) {
                        closeBtn = parent.parentElement.querySelector('button[aria-label*="Close" i], [data-test-id*="close"]');
                    }
                    if (closeBtn) {
                        var cRectCheck = closeBtn.getBoundingClientRect();
                        if (cRectCheck.width > 0 && cRectCheck.height > 0) {
                            setStyleIfChanged(closeBtn, 'width', '38px');
                            setStyleIfChanged(closeBtn, 'minWidth', '38px');
                            setStyleIfChanged(closeBtn, 'padding', '0px');
                            setStyleIfChanged(closeBtn, 'marginRight', '0px');
                            var sRectNow = anchorEl.getBoundingClientRect();
                            var cRectNow = closeBtn.getBoundingClientRect();
                            if (sRectNow.width > 0 && cRectNow.width > 0) {
                                var appliedLeft = parseFloat(closeBtn.style.marginLeft || '0') || 0;
                                var naturalGap = (cRectNow.left - sRectNow.right) - appliedLeft;
                                setStyleIfChanged(closeBtn, 'marginLeft', Math.round(8 - naturalGap) + 'px');
                            } else {
                                setStyleIfChanged(closeBtn, 'marginLeft', '0px');
                            }
                        } else {
                            setStyleIfChanged(closeBtn, 'width', '');
                            setStyleIfChanged(closeBtn, 'minWidth', '');
                            setStyleIfChanged(closeBtn, 'padding', '');
                            setStyleIfChanged(closeBtn, 'marginLeft', '');
                            setStyleIfChanged(closeBtn, 'marginRight', '');
                        }
                    }
                } else {
                    // Ensure desktop header button wrapper expands cleanly for [Refresh, Close]
                    var headerWrap = parent.closest('.sidenav-header-buttons') || parent;
                    if (headerWrap) {
                        setStyleIfChanged(headerWrap, 'width', 'auto');
                        setStyleIfChanged(headerWrap, 'display', 'inline-flex');
                        setStyleIfChanged(headerWrap, 'alignItems', 'center');
                    }
                }

                var headerRow = parent.closest('.toggle-search-container') || parent.parentElement;
                if (headerRow) {
                    setStyleIfChanged(headerRow, 'gap', '4px');
                    var titleGroup = headerRow.querySelector('.sparkle-and-text');
                    if (titleGroup) {
                        setStyleIfChanged(titleGroup, 'minWidth', '0px');
                        setStyleIfChanged(titleGroup, 'flexShrink', '1');
                    }
                }

                var parentCs = window.getComputedStyle(parent);
                if (parentCs.display.indexOf('flex') === -1) {
                    setStyleIfChanged(parent, 'display', 'inline-flex');
                    setStyleIfChanged(parent, 'alignItems', 'center');
                } else {
                    setStyleIfChanged(parent, 'alignItems', 'center');
                    setStyleIfChanged(parent, 'gap', '0px');
                    if (parentCs.justifyContent === 'space-between') {
                        setStyleIfChanged(btn, 'marginLeft', 'auto');
                    }
                }
            }

            function ensureRefreshButton() {
                var activeNav = findActiveNavRoot();
                var anchor = findSidebarHeaderAnchor(activeNav);
                var existing = document.getElementById('gemini-plus-refresh-btn');
                if (!anchor || !anchor.el || !anchor.el.parentElement) {
                    if (existing) existing.style.setProperty('display', 'none', 'important');
                    return;
                }
                var anchorEl = anchor.el;
                var parent = anchorEl.parentElement;

                if (existing) {
                    if (existing.parentElement !== parent || existing.nextElementSibling !== anchorEl) {
                        parent.insertBefore(existing, anchorEl);
                    }
                    syncRefreshButtonLayout(existing, anchorEl, anchor.isSearch, parent, activeNav);
                    return;
                }

                var btn = document.createElement('button');
                btn.id = 'gemini-plus-refresh-btn';
                btn.type = 'button';
                btn.setAttribute('aria-label', 'Refresh');
                btn.title = 'Refresh';
                // Matches Luminous Symbols (28px, weight 260) height and thin stroke girth
                btn.appendChild(
                    svgEl('svg', {
                        viewBox: '0 0 28 28',
                        width: '28',
                        height: '28',
                        fill: 'none',
                        stroke: 'currentColor',
                        'stroke-width': '1.55',
                        'stroke-linecap': 'round',
                        'stroke-linejoin': 'round',
                        'aria-hidden': 'true'
                    }, [
                        svgEl('path', {
                            d: 'M 22.1 16.9 A 8.7 8.7 0 1 1 20.4 8.2'
                        }),
                        svgEl('path', {
                            d: 'M 20.7 4.4 L 20.7 8.7 L 16.4 8.7'
                        })
                    ])
                );

                btn.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    btn.classList.remove('gp-spinning');
                    void btn.offsetWidth;
                    btn.classList.add('gp-spinning');
                    setTimeout(function() {
                        if (window.GeminiPlusBridge && window.GeminiPlusBridge.reloadPage) {
                            window.GeminiPlusBridge.reloadPage();
                        } else {
                            window.location.reload();
                        }
                    }, 180);
                });

                parent.insertBefore(btn, anchorEl);
                syncRefreshButtonLayout(btn, anchorEl, anchor.isSearch, parent, activeNav);
            }

            // 2. Slim non-bold "PLUS" joined directly to the "Gemini" title in the sidebar & pill header ("GeminiPLUS")
            function ensureGeminiPlusTitle() {
                var navRoots = document.querySelectorAll(
                    'bard-sidenav, mat-sidenav, side-navigation-content, .sidenav-with-history-container, [role="navigation"], .side-nav-menu-button, .side-nav-sparkle-button'
                );
                for (var r = 0; r < navRoots.length; r++) {
                    var candidates = navRoots[r].querySelectorAll('.gemini-sidenav-text, a span, span, div, h1');
                    for (var i = 0; i < candidates.length; i++) {
                        var el = candidates[i];
                        if (el.querySelector('.gemini-plus-wordmark-badge')) continue;
                        if (el.classList.contains('gemini-plus-wordmark-badge')) continue;
                        if (el.closest('message-content, model-response, user-query, [role="dialog"], mat-menu-panel')) continue;

                        var hasElementChildWithGemini = false;
                        for (var c = 0; c < el.children.length; c++) {
                            if ((el.children[c].innerText || '').trim() === 'Gemini') {
                                hasElementChildWithGemini = true;
                                break;
                            }
                        }
                        if (hasElementChildWithGemini) continue;

                        var txt = (el.innerText || '').trim();
                        if (txt !== 'Gemini') continue;

                        var cs = window.getComputedStyle(el);
                        var fontSize = parseFloat(cs.fontSize) || 0;
                        if (fontSize < 15) continue;

                        // Trim leading/trailing whitespace inside text nodes so GeminiPLUS has no space
                        for (var n = 0; n < el.childNodes.length; n++) {
                            var node = el.childNodes[n];
                            if (node.nodeType === 3 && node.nodeValue) {
                                node.nodeValue = node.nodeValue.trim();
                            }
                        }

                        el.style.whiteSpace = 'nowrap';
                        el.style.overflow = 'visible';

                        var badge = document.createElement('span');
                        badge.className = 'gemini-plus-wordmark-badge';
                        badge.textContent = 'PLUS';
                        el.appendChild(badge);
                    }
                }
            }

            // 3. Replace the Gemini spark icon on every new chat greeting with the matching Gemini+ logo icon
            function hasVisualSparkContent(el) {
                var tag = (el.tagName || '').toLowerCase();
                if (tag === 'svg' || tag === 'img' || tag === 'canvas' || tag === 'video' ||
                    tag === 'lottie-animation' || tag === 'bard-avatar' || tag === 'bard-logo' ||
                    tag === 'bard-sparkle' || tag === 'gemini-logo' || tag === 'mat-icon') {
                    return true;
                }
                var cs = window.getComputedStyle(el);
                if (cs.backgroundImage && cs.backgroundImage !== 'none') return true;
                var beforeCs = window.getComputedStyle(el, '::before');
                if (beforeCs && ((beforeCs.backgroundImage && beforeCs.backgroundImage !== 'none') ||
                    (beforeCs.content && beforeCs.content.indexOf('url(') !== -1))) {
                    return true;
                }
                var afterCs = window.getComputedStyle(el, '::after');
                if (afterCs && ((afterCs.backgroundImage && afterCs.backgroundImage !== 'none') ||
                    (afterCs.content && afterCs.content.indexOf('url(') !== -1))) {
                    return true;
                }
                return false;
            }

            function findGreetingTextAnchor() {
                var nodes = document.querySelectorAll('h1, h2, h3, p, span, div');
                var primary = null;
                var secondary = null;
                for (var i = 0; i < nodes.length; i++) {
                    var el = nodes[i];
                    if (el.closest('bard-sidenav, mat-sidenav, side-navigation-content, message-content, model-response, user-query, input-area-v2, button, a, [role="dialog"], mat-menu-panel, .cdk-overlay-pane')) {
                        continue;
                    }
                    var txt = (el.innerText || '').replace(/\s+/g, ' ').trim();
                    if (!txt || txt.length > 48) continue;

                    var rect = el.getBoundingClientRect();
                    if (rect.width <= 0 || rect.height <= 0 || rect.top < 70 || rect.top > window.innerHeight * 0.7) {
                        continue;
                    }

                    var isHiLine = /^(Hi|Hello|Hey|Welcome|Good\s+(morning|afternoon|evening))\b/i.test(txt);
                    var isPromptLine = /^(Where should we start|What can I help|How can I help)/i.test(txt);
                    if (!isHiLine && !isPromptLine) continue;

                    var hasMatchingChild = false;
                    for (var c = 0; c < el.children.length; c++) {
                        var childTxt = (el.children[c].innerText || '').replace(/\s+/g, ' ').trim();
                        if (childTxt === txt) {
                            hasMatchingChild = true;
                            break;
                        }
                    }
                    if (hasMatchingChild) continue;

                    if (isHiLine) {
                        if (!primary || rect.width < primary.getBoundingClientRect().width) {
                            primary = el;
                        }
                    } else if (!secondary) {
                        secondary = el;
                    }
                }
                return primary || secondary;
            }

            function collectDescendantsWithShadow(root, out) {
                var list = root.querySelectorAll('*');
                for (var i = 0; i < list.length; i++) {
                    out.push(list[i]);
                    if (list[i].shadowRoot) {
                        collectDescendantsWithShadow(list[i].shadowRoot, out);
                    }
                }
            }

            function replaceSparkElement(target, lightTheme) {
                var rect = target.getBoundingClientRect();
                var baseSize = Math.max(rect.width, rect.height);
                if (baseSize < 16 || baseSize > 76) baseSize = 28;
                var sizePx = Math.round(baseSize * 1.15);
                var replacement = createGeminiPlusLogoSvg(sizePx, lightTheme);
                var cs = window.getComputedStyle(target);

                var targetText = (target.innerText || '').trim();
                if (targetText.length > 0) {
                    target.setAttribute('data-gp-replaced', '1');
                    target.classList.add('gemini-plus-hide-before');
                    replacement.style.marginRight = '8px';
                    target.insertBefore(replacement, target.firstChild);
                } else {
                    replacement.style.marginTop = cs.marginTop;
                    replacement.style.marginBottom = cs.marginBottom;
                    replacement.style.marginLeft = cs.marginLeft;
                    replacement.style.marginRight = cs.marginRight;
                    target.setAttribute('data-gp-replaced', '1');
                    target.classList.add('gemini-plus-spark-hidden');
                    if (target.parentNode) {
                        target.parentNode.insertBefore(replacement, target);
                    }
                }
            }

            function syncExistingGreetingMarks(lightTheme) {
                var plusColor = lightTheme ? '#1F1F1F' : '#FFFFFF';
                var lightFlag = lightTheme ? '1' : '0';
                var existingMarks = document.querySelectorAll('.gemini-plus-greeting-mark');
                var hasVisibleMark = false;
                for (var m = 0; m < existingMarks.length; m++) {
                    var mark = existingMarks[m];
                    var mRect = mark.getBoundingClientRect();
                    if (mRect.width > 0 && mRect.height > 0) {
                        hasVisibleMark = true;
                        if (mark.getAttribute('data-gp-light') !== lightFlag) {
                            mark.setAttribute('data-gp-light', lightFlag);
                            var img = mark.querySelector('img');
                            var sizePx = parseInt(mark.getAttribute('data-gp-size') || '40', 10) || 40;
                            if (img && mark.getAttribute('data-gp-fallback') !== '1') {
                                img.src = buildGeminiPlusLogoDataUri(sizePx, plusColor);
                            }
                            var arms = mark.querySelectorAll('.gp-plus-arm');
                            for (var a = 0; a < arms.length; a++) {
                                arms[a].setAttribute('fill', plusColor);
                            }
                        }
                    }
                }
                return hasVisibleMark;
            }

            function enhanceNewChatGreetingSpark() {
                var lightTheme = isPageLightTheme();
                if (syncExistingGreetingMarks(lightTheme)) return;

                // Direct match for Gemini mobile web's static greeting sparkle
                var directSparkles = document.querySelectorAll(
                    'img.lm-static-sparkle, .static-sparkle-container img, .lm-mobile-sparkle-and-text img'
                );
                for (var d = 0; d < directSparkles.length; d++) {
                    var ds = directSparkles[d];
                    if (ds.getAttribute('data-gp-replaced') === '1') continue;
                    var dr = ds.getBoundingClientRect();
                    if (dr.width > 0 && dr.height > 0) {
                        replaceSparkElement(ds, lightTheme);
                        return;
                    }
                }

                var anchor = findGreetingTextAnchor();
                if (anchor) {
                    var gRect = anchor.getBoundingClientRect();
                    var anchorBefore = window.getComputedStyle(anchor, '::before');
                    if (anchor.getAttribute('data-gp-replaced') !== '1' && anchorBefore &&
                        ((anchorBefore.backgroundImage && anchorBefore.backgroundImage !== 'none') ||
                         (anchorBefore.content && anchorBefore.content.indexOf('url(') !== -1))) {
                        replaceSparkElement(anchor, lightTheme);
                        return;
                    }

                    var searchRoot = anchor.parentElement;
                    for (var up = 0; up < 4 && searchRoot && searchRoot.parentElement; up++) {
                        var parentTag = (searchRoot.parentElement.tagName || '').toLowerCase();
                        if (parentTag === 'body' || parentTag === 'chat-app' || parentTag === 'bard-sidenav-container') {
                            break;
                        }
                        searchRoot = searchRoot.parentElement;
                    }

                    if (searchRoot) {
                        var all = [];
                        collectDescendantsWithShadow(searchRoot, all);
                        var bestMatch = null;
                        var bestScore = -1;

                        for (var i = 0; i < all.length; i++) {
                            var el = all[i];
                            if (el === anchor || el.contains(anchor)) continue;
                            if (el.closest && el.closest('.gemini-plus-greeting-mark, button, a, [role="button"], mat-chip, bard-sidenav, mat-sidenav')) continue;
                            if (el.getAttribute && el.getAttribute('data-gp-replaced') === '1') continue;

                            var r = el.getBoundingClientRect();
                            if (r.width < 14 || r.height < 14 || r.width > 76 || r.height > 76) continue;
                            var aspect = r.width / r.height;
                            if (aspect < 0.65 || aspect > 1.45) continue;

                            var centerDy = Math.abs((r.top + r.bottom) / 2 - (gRect.top + gRect.bottom) / 2);
                            var isLeftOfGreeting = r.right <= gRect.left + 20 && (gRect.left - r.right) <= 56 && centerDy <= 42;
                            var isAboveGreeting = r.bottom <= gRect.top + 20 && (gRect.top - r.bottom) <= 56 && Math.abs(r.left - gRect.left) <= 84;
                            if (!isLeftOfGreeting && !isAboveGreeting) continue;

                            if (!hasVisualSparkContent(el)) continue;

                            var tag = (el.tagName || '').toLowerCase();
                            var score = 1;
                            if (tag === 'svg' || tag === 'img' || tag === 'canvas') score = 4;
                            else if (tag === 'lottie-animation' || tag === 'bard-avatar' || tag === 'bard-logo') score = 3;
                            else if (el.children.length === 0) score = 2;
                            if (isLeftOfGreeting) score += 2;

                            if (score > bestScore) {
                                bestScore = score;
                                bestMatch = el;
                            }
                        }

                        if (bestMatch) {
                            replaceSparkElement(bestMatch, lightTheme);
                            return;
                        }
                    }
                }

                var containers = document.querySelectorAll(
                    'zero-state-v2, modular-zero-state, greeting, [class*="zero-state"], [class*="greeting"]'
                );
                for (var c = 0; c < containers.length; c++) {
                    var cont = containers[c];
                    var cRect = cont.getBoundingClientRect();
                    if (cRect.width <= 0 || cRect.height <= 0) continue;

                    var items = [];
                    collectDescendantsWithShadow(cont, items);
                    for (var k = 0; k < items.length; k++) {
                        var item = items[k];
                        if (item.closest && item.closest('.gemini-plus-greeting-mark, button, a, [role="button"], mat-chip, bard-sidenav, mat-sidenav')) continue;
                        if (item.getAttribute && item.getAttribute('data-gp-replaced') === '1') continue;
                        if ((item.innerText || '').trim().length > 0) continue;

                        var ir = item.getBoundingClientRect();
                        if (ir.width < 16 || ir.height < 16 || ir.width > 72 || ir.height > 72) continue;
                        if (ir.top < 70 || ir.top > window.innerHeight * 0.65) continue;
                        var iAspect = ir.width / ir.height;
                        if (iAspect < 0.7 || iAspect > 1.4) continue;
                        if (!hasVisualSparkContent(item)) continue;

                        replaceSparkElement(item, lightTheme);
                        return;
                    }
                }
            }

            // 4. Replace side drawer "Get App" button with "Open Browser?" and ensure it stays
            // mounted across fold/unfold, collapsed rail, expanded drawer, signed-in, and signed-out states.
            function isSideGetAppHref(href) {
                if (!href) return false;
                var h = href.toLowerCase();
                return h.indexOf('play.google.com/store/apps') !== -1 ||
                    h.indexOf('market://') === 0 ||
                    h.indexOf('app.goo.gl') !== -1 ||
                    h.indexOf('gemini.google.com/download') !== -1 ||
                    h.indexOf('g.co/gemini/app') !== -1 ||
                    (h.indexOf('intent://') === 0 && (h.indexOf('com.google.android.apps.bard') !== -1 || h.indexOf('com.android.vending') !== -1));
            }

            function findSidebarGetAppButton(activeNav) {
                if (!activeNav) return null;
                var controls = activeNav.querySelectorAll('button, a, [role="button"]');
                for (var i = 0; i < controls.length; i++) {
                    var el = controls[i];
                    if (el.id === 'gemini-plus-open-browser-btn' || el.id === 'gemini-plus-refresh-btn') continue;
                    if (el.closest('.conversation, [data-test-id*="conversation"], .conversations-list-container, a[href*="/app/"]')) continue;
                    var parentCs = el.parentElement ? window.getComputedStyle(el.parentElement) : null;
                    if (parentCs && parentCs.display === 'none') continue;

                    if (el.getAttribute('data-gp-replaced-get-app') === '1') {
                        return el;
                    }

                    var label = (el.innerText || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                    var href = el.getAttribute('href') || '';
                    if (/^(get|download|open in)\s+(the\s+)?(gemini\s+)?app$/i.test(label) || isSideGetAppHref(href)) {
                        return el;
                    }
                }
                return null;
            }

            function findFallbackFooterHost(activeNav) {
                var hostSelectors = [
                    'sidenav-mavatar-footer',
                    '.desktop-controls',
                    '.mavatar-signed-out-buttons',
                    '.overflow-container'
                ];
                for (var i = 0; i < hostSelectors.length; i++) {
                    var host = activeNav.querySelector(hostSelectors[i]);
                    if (host && window.getComputedStyle(host).display !== 'none') {
                        return { el: host, stackColumn: hostSelectors[i] === 'sidenav-mavatar-footer' };
                    }
                }
                return { el: activeNav, stackColumn: false };
            }

            function getNgContentAttr(el) {
                if (!el || !el.attributes) return null;
                for (var i = 0; i < el.attributes.length; i++) {
                    var name = el.attributes[i].name;
                    if (name.indexOf('_ngcontent-') === 0) return name;
                }
                return null;
            }

            function buildOpenBrowserButtonElement(sourceBtn, standaloneMode) {
                var btn = document.createElement('button');
                btn.id = 'gemini-plus-open-browser-btn';
                btn.type = 'button';
                btn.setAttribute('aria-label', 'Open Browser?');
                btn.title = 'Open Browser?';

                var ngAttr = sourceBtn ? getNgContentAttr(sourceBtn) : null;
                if (ngAttr) btn.setAttribute(ngAttr, '');

                var copiedClasses = [];
                if (sourceBtn) {
                    var rawClasses = (sourceBtn.className || '').split(/\s+/);
                    for (var c = 0; c < rawClasses.length; c++) {
                        var cls = rawClasses[c];
                        if (!cls) continue;
                        if (cls === 'gemini-plus-hidden' || cls === 'ng-star-inserted' || cls.indexOf('mat-badge') === 0) {
                            continue;
                        }
                        copiedClasses.push(cls);
                    }
                }
                if (standaloneMode) {
                    copiedClasses.push('gp-open-browser-standalone');
                }
                if (copiedClasses.length > 0) {
                    btn.className = copiedClasses.join(' ');
                }

                var rippleSpan = document.createElement('span');
                rippleSpan.className = 'mat-mdc-button-persistent-ripple mdc-button__ripple';

                var mdcLabel = document.createElement('span');
                mdcLabel.className = 'mdc-button__label';

                var gemContent = document.createElement('span');
                gemContent.className = 'gem-button-content';
                if (ngAttr) gemContent.setAttribute(ngAttr, '');

                var iconContainer = document.createElement('span');
                iconContainer.className = 'gem-button-icon-container gp-open-browser-icon';
                if (ngAttr) iconContainer.setAttribute(ngAttr, '');
                iconContainer.appendChild(
                    svgEl('svg', {
                        viewBox: '0 0 24 24',
                        width: '20',
                        height: '20',
                        fill: 'none',
                        stroke: 'currentColor',
                        'stroke-width': '1.85',
                        'stroke-linecap': 'round',
                        'stroke-linejoin': 'round',
                        'aria-hidden': 'true'
                    }, [
                        svgEl('path', {
                            d: 'M9 20H5.5A2.5 2.5 0 0 1 3 17.5V6.5A2.5 2.5 0 0 1 5.5 4h13A2.5 2.5 0 0 1 21 6.5v11a2.5 2.5 0 0 1-2.5 2.5H15'
                        }),
                        svgEl('path', {
                            d: 'M3 8.5h18'
                        }),
                        svgEl('path', {
                            d: 'M12 20V12m0 0-3 3m3-3 3 3'
                        })
                    ])
                );

                var textSpan = document.createElement('span');
                textSpan.className = 'gds-body-m gp-open-browser-label';
                if (ngAttr) textSpan.setAttribute(ngAttr, '');
                textSpan.textContent = 'Open Browser?';

                gemContent.appendChild(iconContainer);
                gemContent.appendChild(textSpan);
                mdcLabel.appendChild(gemContent);

                var focusIndicator = document.createElement('span');
                focusIndicator.className = 'mat-focus-indicator';

                var touchTarget = document.createElement('span');
                touchTarget.className = 'mat-mdc-button-touch-target';

                btn.appendChild(rippleSpan);
                btn.appendChild(mdcLabel);
                btn.appendChild(focusIndicator);
                btn.appendChild(touchTarget);

                btn.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    if (window.GeminiPlusBridge && window.GeminiPlusBridge.openInExternalBrowser) {
                        window.GeminiPlusBridge.openInExternalBrowser();
                    } else {
                        window.open('https://gemini.google.com/app', '_blank', 'noopener,noreferrer');
                    }
                });

                return btn;
            }

            function syncOpenBrowserLayout(btn, activeNav, standaloneMode) {
                var navRoot = activeNav || btn.closest(
                    'side-navigation-content, bard-sidenav, mat-sidenav, .sidenav-with-history-container'
                );
                var navWidth = navRoot ? navRoot.getBoundingClientRect().width : window.innerWidth;
                var container = navRoot ? (navRoot.querySelector('.sidenav-with-history-container') || navRoot) : null;
                var footerRow = navRoot ? navRoot.querySelector('.mavatar-footer-row') : null;
                var isCollapsedClass = !!(
                    (navRoot && navRoot.classList && navRoot.classList.contains('collapsed')) ||
                    (container && container.classList && container.classList.contains('collapsed')) ||
                    (footerRow && footerRow.classList && footerRow.classList.contains('collapsed'))
                );
                var isCompactRail = isCollapsedClass || !!(navRoot && navWidth > 0 && navWidth < 160);
                if (standaloneMode) {
                    btn.classList.add('gp-open-browser-standalone');
                } else {
                    btn.classList.remove('gp-open-browser-standalone');
                }
                if (isCompactRail) {
                    btn.classList.add('gp-rail-compact');
                    var iconRef = navRoot.querySelector('button[aria-label*="Settings" i], button[aria-label*="Sign in" i]');
                    var iconColor = iconRef ? window.getComputedStyle(iconRef).color : '';
                    if (!iconColor || isTransparentColor(iconColor)) {
                        iconColor = isPageLightTheme() ? '#444746' : '#E3E3E3';
                    }
                    setStyleIfChanged(btn, 'color', iconColor);
                } else {
                    btn.classList.remove('gp-rail-compact');
                    setStyleIfChanged(btn, 'color', '');
                }
            }

            function clearFooterStackClasses() {
                var stacked = document.querySelectorAll('.gp-footer-stack');
                for (var i = 0; i < stacked.length; i++) {
                    stacked[i].classList.remove('gp-footer-stack');
                }
            }

            function ensureOpenBrowserButton() {
                var activeNav = findActiveNavRoot();
                if (!activeNav) return;

                var allBtns = document.querySelectorAll('#gemini-plus-open-browser-btn');
                for (var d = 1; d < allBtns.length; d++) {
                    if (allBtns[d].parentNode) allBtns[d].parentNode.removeChild(allBtns[d]);
                }
                var existing = document.getElementById('gemini-plus-open-browser-btn');

                var getAppBtn = findSidebarGetAppButton(activeNav);
                if (getAppBtn && getAppBtn.parentElement) {
                    clearFooterStackClasses();
                    getAppBtn.setAttribute('data-gp-replaced-get-app', '1');
                    getAppBtn.classList.add('gemini-plus-hidden');

                    var parent = getAppBtn.parentElement;
                    var btn = existing || buildOpenBrowserButtonElement(getAppBtn, false);
                    if (btn.classList.contains('gp-open-browser-standalone')) {
                        var rebuilt = buildOpenBrowserButtonElement(getAppBtn, false);
                        if (btn.parentNode) btn.parentNode.replaceChild(rebuilt, btn);
                        btn = rebuilt;
                    }
                    if (btn.parentElement !== parent || btn.nextElementSibling !== getAppBtn) {
                        parent.insertBefore(btn, getAppBtn);
                    }
                    syncOpenBrowserLayout(btn, activeNav, false);
                    return;
                }

                // Fallback when Angular omits Get App (unfolded collapsed rail or signed-in tablet/desktop drawer)
                var footerTarget = findFallbackFooterHost(activeNav);
                if (!footerTarget || !footerTarget.el) return;
                var host = footerTarget.el;
                if (footerTarget.stackColumn) {
                    host.classList.add('gp-footer-stack');
                } else {
                    clearFooterStackClasses();
                }
                var fallbackBtn = existing || buildOpenBrowserButtonElement(null, true);
                if (fallbackBtn.parentElement !== host) {
                    host.appendChild(fallbackBtn);
                }
                syncOpenBrowserLayout(fallbackBtn, activeNav, true);
            }

            function runAllEnhancements() {
                try { ensureRefreshButton(); } catch (_) {}
                try { ensureGeminiPlusTitle(); } catch (_) {}
                try { enhanceNewChatGreetingSpark(); } catch (_) {}
                try { ensureOpenBrowserButton(); } catch (_) {}
            }

            window.__geminiPlusRunEnhancements = runAllEnhancements;

            if (window.__geminiPlusUiEnhancementsInstalled) {
                runAllEnhancements();
                return;
            }
            window.__geminiPlusUiEnhancementsInstalled = true;

            function isEditorElement(node) {
                var el = node && node.nodeType === 1 ? node : (node ? node.parentElement : null);
                return !!(el && el.closest && el.closest(
                    'rich-textarea, input-area-v2, input, textarea, [contenteditable="true"]'
                ));
            }

            var timer = null;
            function scheduleEnhancements() {
                if (timer) return;
                timer = setTimeout(function() {
                    timer = null;
                    runAllEnhancements();
                }, 100);
            }

            var observer = new MutationObserver(function(mutations) {
                var hasNonEditorMutation = false;
                for (var i = 0; i < mutations.length; i++) {
                    if (!isEditorElement(mutations[i].target)) {
                        hasNonEditorMutation = true;
                        break;
                    }
                }
                if (hasNonEditorMutation) scheduleEnhancements();
            });
            observer.observe(document.documentElement, {
                childList: true,
                subtree: true,
                attributes: true,
                attributeFilter: ['class', 'style', 'aria-hidden']
            });

            document.addEventListener('click', function(e) {
                if (isEditorElement(e.target)) return;
                setTimeout(runAllEnhancements, 80);
                setTimeout(runAllEnhancements, 300);
                setTimeout(runAllEnhancements, 700);
            }, true);
            window.addEventListener('popstate', function() {
                runAllEnhancements();
                scheduleEnhancements();
            });
            window.addEventListener('resize', function() {
                runAllEnhancements();
                scheduleEnhancements();
                setTimeout(runAllEnhancements, 400);
            });
            window.addEventListener('transitionend', scheduleEnhancements, true);

            runAllEnhancements();
            setTimeout(runAllEnhancements, 350);
            setTimeout(runAllEnhancements, 1000);
            setTimeout(runAllEnhancements, 2000);
        })();
    """
}
