function tvRemote(command) {
    const skipControls = '.mgp_skipAd,.mgp_adSkipButton,.mgp_adSkip,.vjs-skip-button,.ima-skip-button,.jw-skip,.jw-skiptext,'
        + '[data-action=skip-ad],[id*=skipAd i],[class*=skipAd i],[class*=ad-skip i],[class*=skip-ad i]';
    const playerControls = '.plyr__control[data-plyr=fullscreen],.vjs-fullscreen-control,.jw-icon-fullscreen,.mgp_fullscreen,[data-action=fullscreen],'
        + skipControls;
    const playerArea = '.plyr,.video-js,.jwplayer,.mgp_container,[data-video-player],#playerWrapper,.videoPlayerWrapper';
    const selector = 'a[href],button,input:not([type=hidden]),select,textarea,summary,iframe,video,[role=button],[role=link],[role=menuitem],[tabindex],'
        + playerControls;
    const secondSite = location.hostname === 'sex-studentki.live' || location.hostname.endsWith('.sex-studentki.live');
    const firstSite = location.hostname === 'pornhub.com' || location.hostname.endsWith('.pornhub.com');
    const secondBars = '#header .menu,.submenu-container,.submenu.has-yr-link';
    const firstBars = '#mobileHeader .bottomNav,#mobileHeader .orientationMenuWrap,.headerPaidTabs';
    const firstThumb = 'a[href*="view_video.php"]:is(.imageLink,.js-videoPreview,:has(img))';
    const secondCardLink = '.videos-page .video > a[href*="/video/"]';
    const secondCard = element => {
        if (!secondSite || !element?.matches(secondCardLink)
                || element !== element.parentElement.querySelector(':scope > a[href*="/video/"]')) return null;
        return element.origin === location.origin && /^\/video\/[^/]+/.test(element.pathname) ? element.href : null;
    };
    const isVideoCard = element => !!((firstSite && element?.matches(firstThumb)) || secondCard(element));
    const siteHeader = 'header,nav,[role=banner],[role=navigation],#header,#main-menu,#leftMenu,.submenu-container,' + firstBars;
    const sectionNodes = () => {
        const found = [];
        const labels = new Set();
        const chrome = document.querySelectorAll(siteHeader);
        for (const container of chrome) {
            if (container.closest('main,article,[role=main],[role=dialog]')
                    || container.getBoundingClientRect().top + scrollY > 420) continue;
            for (const element of container.querySelectorAll('a[href],button,[role=button],[role=menuitem]')) {
                if (element.matches(':disabled,[aria-disabled=true]')
                        || element.closest('form,[role=dialog]')) continue;
                if (firstSite && element.closest('#leftMenu .js-subMenu')) continue;
                if (firstSite && element.matches('[data-event="header_paid_tabs"],.js-headerUploadBtn,.js-liveCam')) continue;
                let icon = '';
                if (element.matches('#headerUserIcon') || element.querySelector('.icon-user,.ph-icon-user-circle')) icon = 'Вход и профиль';
                else if (element.querySelector('.icon-search-1,.ph-icon-search')) icon = 'Поиск';
                else if (element.matches('#mobileNavigation')) icon = 'Меню сайта';
                else if (element.querySelector('.icon-comment')) icon = 'Комментарии';
                else if (element.querySelector('.icon-flash-2')) icon = 'Популярное';
                const text = (element.getAttribute('aria-label') || element.innerText || element.title
                    || icon || element.textContent || '')
                    .replace(/\s+/g, ' ').trim();
                if (text.length < 2 || text.length > 58) continue;
                const href = element.getAttribute('href');
                if (href && /^(javascript|mailto|tel):/i.test(href)) continue;
                element.setAttribute('data-tvlinks-section', '');
                if (labels.has(text.toLowerCase())) continue;
                found.push({ element, text });
                labels.add(text.toLowerCase());
            }
        }
        if (!firstSite) return found;
        const priority = text => /^(?:поиск|вход и профиль|категории|видео|меню сайта)$/i.test(text) ? 0 : 1;
        return found.sort((a,b) => priority(a.text) - priority(b.text)).slice(0, 30);
    };
    const state = window.__tvlinksState ||= {};
    const focused = document.activeElement;
    const active = focused?.matches('input,textarea,select,[contenteditable=true]')
        ? focused : state.selected?.isConnected ? state.selected : focused;
    const viewport = window.visualViewport;
    const width = viewport?.width || window.innerWidth;
    const height = viewport?.height || window.innerHeight;
    const left = viewport?.offsetLeft || 0;
    const top = viewport?.offsetTop || 0;
    const cardSurface = element => {
        if (isVideoCard(element)) {
            for (const media of element.querySelectorAll('img,video')) {
                if (media.clientWidth > 2 && media.clientHeight > 2) return media;
            }
        }
        return element;
    };
    const focusRect = element => cardSurface(element).getBoundingClientRect();
    const current = active && focusRect(active);
    const visible = rect => rect.width > 2 && rect.height > 2
        && rect.right > left && rect.bottom > top && rect.left < left + width && rect.top < top + height;
    const point = rect => [
        Math.round((Math.max(left, rect.left) + Math.min(left + width, rect.right)) / 2),
        Math.round((Math.max(top, rect.top) + Math.min(top + height, rect.bottom)) / 2)
    ];
    const coordinates = ([x, y]) => [x - left, y - top, width, height];
    const clickPoint = (element, rect) => {
        const [x, y] = point(rect);
        const points = [[x, y], [x, Math.max(top + 1, rect.top + 5)], [Math.max(left + 1, rect.left + 5), y],
            [Math.min(left + width - 1, rect.right - 5), y]];
        return points.find(([px, py]) => element.contains(document.elementFromPoint(px, py)));
    };
    const adSkip = () => {
        const labeled = document.querySelectorAll(skipControls + ',[aria-label*="Skip ad" i],[aria-label*="Пропустить рекламу" i],'
            + '[title*="Skip ad" i],.mgp_container button,.mgp_container [role=button],.plyr button,'
            + ':is([id^=player],[class*=mgp],[data-video-player]) [class*=skip i]');
        for (const candidate of labeled) {
            if (candidate.matches(':disabled,[aria-disabled=true],[disabled]')) continue;
            const label = (candidate.getAttribute('aria-label') || candidate.getAttribute('title') || candidate.textContent || '')
                .trim().replace(/\s+/g, ' ');
            if (!candidate.matches(skipControls) && !/^(?:skip (?:this )?ad(?:vertisement)?|пропустить рекламу)(?:\s*[›»→])?$/i.test(label)) continue;
            if (candidate.matches('.jw-skip:not(.jw-skippable),.ima-skip-button:not(.ima-skip-button-enabled),.vjs-skip-button:not(.enabled)')
                    || /(?:skip .* in \d|через\s+\d|^\d+$)/i.test(label)) continue;
            const button = candidate.closest('button,[role=button],.jw-skip,.ima-skip-button,.vjs-skip-button') || candidate;
            const rect = button.getBoundingClientRect();
            const style = getComputedStyle(button);
            if (visible(rect) && style.visibility === 'visible' && Number(style.opacity) > 0
                    && clickPoint(button, rect)) return button;
        }
        return null;
    };
    const selectElement = (element, rect) => {
        state.selected?.removeAttribute('data-tvlinks-selected');
        state.selected?.removeAttribute('data-tvlinks-card-selected');
        state.selected = element;
        const card = isVideoCard(element);
        element.setAttribute('data-tvlinks-selected', '');
        element.toggleAttribute('data-tvlinks-card-selected', card);
        element.focus({preventScroll: true});
        if (secondCard(element)) {
            cardSurface(element).scrollIntoView({block:'center', inline:'nearest', behavior:'instant'});
            rect = focusRect(element);
        }
        state.lastPoint = point(rect);
        if (card) {
            if (!state.cardFrame) {
                const frame = document.createElement('div');
                frame.setAttribute('data-tvlinks-card-frame', '');
                frame.setAttribute('aria-hidden', 'true');
                Object.assign(frame.style, {position:'fixed', boxSizing:'border-box', pointerEvents:'none',
                    zIndex:'2147483001', border:'3px solid #a6f3be', borderRadius:'6px', display:'none'});
                document.body.append(frame);
                state.cardFrame = frame;
                state.drawCardFrame = () => {
                    const selected = state.selected;
                    const box = isVideoCard(selected) ? focusRect(selected) : null;
                    if (!selected?.isConnected || !box || box.width <= 2
                            || box.height <= 2 || document.fullscreenElement) {
                        frame.style.display = 'none';
                        return;
                    }
                    Object.assign(frame.style, {display:'block', left:box.left + 'px', top:box.top + 'px',
                        width:box.width + 'px', height:box.height + 'px'});
                };
                window.addEventListener('scroll', state.drawCardFrame, {capture:true, passive:true});
                window.addEventListener('resize', state.drawCardFrame);
                document.addEventListener('fullscreenchange', state.drawCardFrame);
            }
        }
        state.drawCardFrame?.();
    };
    const target = element => {
        let preview = element.querySelector('img,video');
        if (!preview && element.closest('.videoblock,[data-video-id],article')) {
            preview = element.closest('.videoblock,[data-video-id],article').querySelector('a img,video[muted]');
        }
        const rect = preview && preview.getBoundingClientRect();
        return rect && visible(rect) && rect.width >= 90 && rect.height >= 48
            ? coordinates(point(rect)) : null;
    };

    const hideAdBanners = () => {
        if (!document.documentElement.hasAttribute('data-tvlinks-ads')) return;
        if (secondSite && window.biads && state.adModule !== window.biads) {
            state.adModule = window.biads;
            for (const name of ['initCli','initTeasers','isInpageAllowedAfterClosing']) {
                if (typeof state.adModule[name] === 'function') state.adModule[name] = () => false;
            }
        }
        for (const candidate of document.querySelectorAll('body *:is([class*="notif"],[id*="notif"],[class*="push"],[id*="push"],[class*="toast"],[id*="toast"],[style*="fixed"])')) {
            if (candidate.matches('[data-tvlinks-ad-banner]')) continue;
            const rect = candidate.getBoundingClientRect();
            if (rect.height > 260 || rect.width < 160 || !visible(rect)
                    || !/(?:1x\s*bet|1xставка|бонус\s+за\s+регистрацию)/i.test(candidate.textContent.slice(0, 900))) continue;
            let fixed = candidate;
            while (fixed && fixed !== document.body && getComputedStyle(fixed).position !== 'fixed') fixed = fixed.parentElement;
            if (fixed && fixed !== document.body && fixed.getBoundingClientRect().height <= 280) {
                fixed.setAttribute('data-tvlinks-ad-banner', '');
            }
        }
    };

    if (command === 'adsOn' || command === 'adsOff') {
        state.adObserver?.disconnect();
        document.documentElement.toggleAttribute('data-tvlinks-ads', command === 'adsOn');
        if (command === 'adsOff') return null;
        if (!document.getElementById('tvlinks-ad-style')) {
            const style = document.createElement('style');
            style.id = 'tvlinks-ad-style';
            style.textContent = 'html[data-tvlinks-ads] :is(.middleOutstreamPlayer,.relatedOutstreamPlayer,'
                + '#aniview-ads,#aniview--player,.aniview-inline-player,[data-tvlinks-ad-banner],'
                + 'iframe[src*="trafficjunky.net"],iframe[src*="trafficjunky.com"],iframe[src*="exoclick.com"],iframe[src*="juicyads.com"],'
                + 'iframe[src*="octo25.me"],iframe[src*="aniview.com"]){display:none!important}';
            if (location.hostname.endsWith('.pornhub.com') || location.hostname === 'pornhub.com') {
                style.textContent += 'html[data-tvlinks-ads] :is(.sideAds,.js_promoItem,.sniperModeEngaged,.adsbytrafficjunky,'
                    + 'div[id^="customSkin"],.adsRemoveButtonWrapper,a[data-event="header_paid_tabs"],'
                    + 'a[href^="https://ads.trafficjunky.net/"]){display:none!important}';
            }
            document.documentElement.append(style);
        }
        let queued = false;
        state.adObserver = new MutationObserver(records => {
            if (queued || !records.some(record => record.addedNodes.length)) return;
            queued = true;
            window.setTimeout(() => {
                queued = false;
                hideAdBanners();
            }, 200);
        });
        state.adObserver.observe(document.body, {childList:true, subtree:true});
        hideAdBanners();
        return null;
    }

    if (command === 'preview' || command === 'stopPreview') {
        const previous = document.querySelector('[data-tvlinks-preview]');
        if (previous) {
            previous.pause();
            previous.removeAttribute('src');
            previous.load();
            previous.remove();
        }
        if (command === 'stopPreview' || !active) return null;
        const card = active.closest('a[data-webm]') || active.querySelector('a[data-webm]');
        const image = card && card.querySelector('img');
        if (!image) return null;
        const url = new URL(card.getAttribute('data-webm'), location.href);
        const rect = image.getBoundingClientRect();
        if (url.protocol !== 'https:' || !url.hostname.endsWith('.phncdn.com') || !visible(rect)) return null;
        const preview = document.createElement('video');
        preview.setAttribute('data-tvlinks-preview', '');
        preview.muted = true;
        preview.defaultMuted = true;
        preview.playsInline = true;
        preview.loop = true;
        preview.setAttribute('aria-hidden', 'true');
        Object.assign(preview.style, {
            position: 'fixed', pointerEvents: 'none', zIndex: '2147483000', objectFit: 'cover',
            left: rect.left + 'px', top: rect.top + 'px', width: rect.width + 'px', height: rect.height + 'px',
            opacity: '0',
        });
        preview.addEventListener('playing', () => { preview.style.opacity = '1'; }, {once: true});
        preview.src = url.href;
        document.body.append(preview);
        preview.play().catch(() => preview.remove());
        return null;
    }

    if (command === 'sections' || command === 'prepare') {
        const sections = sectionNodes();
        if (sections.length && !document.getElementById('tvlinks-nav-style')) {
            const style = document.createElement('style');
            style.id = 'tvlinks-nav-style';
            style.textContent = 'html[data-tvlinks-reduce-nav] :is([data-tvlinks-nav],[data-tvlinks-hidden-section]){display:none!important}';
            if (firstSite) {
                style.textContent += 'html[data-tvlinks-reduce-nav] :is(' + firstBars + ',#mobileHeader .js-headerUploadBtn){display:none!important}';
            }
            document.documentElement.append(style);
        }
        for (const navigation of document.querySelectorAll('nav,[role=navigation],#mobileHeader .bottomNav,' + secondBars)) {
            if (navigation.closest('main,article,[role=main],[role=dialog]')
                    || navigation.querySelector('input,select,textarea,form,[role=dialog]')) continue;
            const controls = Array.from(navigation.querySelectorAll('a[href],button,[role=menuitem]'));
            if (controls.length && (secondSite && navigation.matches(secondBars)
                    ? controls.some(element => element.hasAttribute('data-tvlinks-section'))
                    : navigation.getBoundingClientRect().height <= 180
                    && controls.every(element => element.hasAttribute('data-tvlinks-section')))) {
                navigation.setAttribute('data-tvlinks-nav', '');
            }
        }
        if (secondSite) {
            for (const control of document.querySelectorAll('#header .menu [data-tvlinks-section]')) {
                if (!control.matches('[type=submit]') && !control.querySelector('.icon-user,.icon-search-1')) {
                    control.setAttribute('data-tvlinks-hidden-section', '');
                }
            }
        }
        if (sections.length && command === 'prepare') document.documentElement.setAttribute('data-tvlinks-reduce-nav', '');
        if (command === 'sections') {
            window.__tvlinksSections = sections.map(section => section.element);
            return sections.map(section => section.text);
        }
        if (active?.hasAttribute('data-tvlinks-section')) active.blur();
        hideAdBanners();
        return null;
    }

    if (command.startsWith('section:')) {
        const element = window.__tvlinksSections?.[Number(command.slice(8))];
        if (!element || !element.isConnected) return null;
        if (visible(element.getBoundingClientRect())) {
            element.focus({preventScroll: true});
            const at = clickPoint(element, element.getBoundingClientRect());
            if (at) return coordinates(at);
        }
        element.click();
        return null;
    }

    if (command === 'fullscreen' || command === 'playback' || command === 'media' || command === 'rewind'
            || command === 'forward' || command === 'skipAd' || command.startsWith('seek:')) {
        const skip = command === 'skipAd' || command === 'playback' ? adSkip() : null;
        if (command === 'skipAd') {
            if (!skip) return null;
            skip.click();
            return true;
        }
        const players = Array.from(document.querySelectorAll('video:not([data-tvlinks-preview]),iframe[allowfullscreen],iframe[allow*=fullscreen]'))
            .filter(element => {
                const rect = element.getBoundingClientRect();
                return rect.width >= 160 && rect.height >= 80 && !element.closest('.middleOutstreamPlayer,[data-tvlinks-ad-banner]');
            });
        const primary = players.find(element => element.matches(firstSite ? 'video.player-html5' : 'video#player'));
        const player = primary || players.find(element => element.tagName === 'VIDEO' && !element.paused
            && !element.closest('.ima-ad-container,.mgp_adContainer,.jw-ads'))
            || players.find(element => element === active || element.closest(playerArea)?.contains(active)) || players[0];
        const status = () => {
            const isVideo = player?.tagName === 'VIDEO';
            const ready = !!adSkip();
            const ad = ready || isVideo && !!player.closest('.ima-ad-container,.mgp_adContainer,.jw-ads');
            const duration = isVideo && !ad && Number.isFinite(player.duration) ? player.duration : 0;
            return [isVideo && Number.isFinite(player.currentTime) ? player.currentTime : 0,
                duration, !isVideo || player.paused || firstSite && !player.currentSrc, ad, ready];
        };
        if (command === 'playback') return status();
        if (!player) return null;
        if (command !== 'fullscreen') {
            if (player.tagName !== 'VIDEO') return null;
            if (command === 'media') {
                const availableSkip = adSkip();
                if (availableSkip) availableSkip.click();
                else if (firstSite && !player.currentSrc && player.readyState === 0) {
                    const area = player.closest(playerArea) || player.parentElement;
                    const start = Array.from(area.querySelectorAll('button,[role=button],[class*=playBtn i],[class*=playButton i]'))
                        .find(control => {
                            const name = [control.getAttribute('class'), control.getAttribute('aria-label'), control.getAttribute('title')].join(' ');
                            const rect = control.getBoundingClientRect();
                            return /\bplay\b|playBtn|playButton|воспроизвести/i.test(name) && visible(rect) && clickPoint(control, rect);
                        });
                    const rect = player.getBoundingClientRect();
                    if (start) return [...coordinates(clickPoint(start, start.getBoundingClientRect())), 'activate'];
                    if (visible(rect)) {
                        const at = point(rect);
                        const hit = document.elementFromPoint(...at);
                        if (hit && area.contains(hit) && !hit.closest('a[href],input,select,textarea')
                                && !hit.closest('[data-tvlinks-ad-banner]')) return [...coordinates(at), 'activate'];
                    }
                    return status();
                }
                else if (player.paused) player.play().catch(() => {});
                else player.pause();
            } else if (status()[1] > 0) {
                const next = command.startsWith('seek:') ? Number(command.slice(5))
                    : player.currentTime + (command === 'forward' ? 10 : -10);
                if (Number.isFinite(next)) player.currentTime = Math.max(0, Math.min(player.duration, next));
            }
            return status();
        }
        if (!document.fullscreenEnabled) return null;
        document.querySelector('[data-tvlinks-fullscreen-action]')?.remove();
        const trigger = document.createElement('button');
        trigger.setAttribute('data-tvlinks-fullscreen-action', '');
        trigger.textContent = 'Полный экран';
        Object.assign(trigger.style, {position: 'fixed', inset: '0', width: '100%', height: '100%',
            opacity: '0.01', zIndex: '2147483647', padding: '0', border: '0'});
        const container = player.closest(playerArea) || player;
        trigger.addEventListener('click', () => {
            trigger.remove();
            container.requestFullscreen({navigationUI: 'hide'}).catch(error => {
                window.dispatchEvent(new CustomEvent('tvlinksfullscreenerror', {detail: error.name}));
            });
        }, {once: true});
        document.body.append(trigger);
        window.setTimeout(() => trigger.remove(), 600);
        return [width / 2, height / 2, width, height];
    }

    const cardUrl = command === 'ok' && secondCard(active);
    if (cardUrl) {
        location.assign(cardUrl);
        return null;
    }

    if (command === 'ok' && active && active.matches(selector) && visible(current)) {
        const availableSkip = adSkip();
        if (availableSkip && (active === availableSkip || active.matches('video,iframe') || active.closest(playerArea))) {
            return coordinates(clickPoint(availableSkip, availableSkip.getBoundingClientRect()));
        }
        if (active.matches('video,iframe')) return 'player';
        const at = clickPoint(active, current);
        if (at) return coordinates(at);
        return null;
    }

    if (!document.getElementById('tvlinks-focus-style')) {
        const style = document.createElement('style');
        style.id = 'tvlinks-focus-style';
        style.textContent = 'html[data-tvlinks-focus] :is([data-tvlinks-selected]:not([data-tvlinks-card-selected]),input:focus,textarea:focus,select:focus)'
            + '{outline:3px solid #a6f3be!important;outline-offset:-3px!important}'
            + 'html[data-tvlinks-focus] .plyr:has([data-tvlinks-selected]) .plyr__controls'
            + '{opacity:1!important;transform:none!important;pointer-events:auto!important}'
            + 'html[data-tvlinks-focus] :is(.mgp_container,.jwplayer,.video-js):has([data-tvlinks-selected])'
            + ' :is(.mgp_controls,.jw-controlbar,.vjs-control-bar){visibility:visible!important;opacity:1!important;pointer-events:auto!important}';
        document.documentElement.append(style);
    }
    if (command === 'clear') {
        document.documentElement.removeAttribute('data-tvlinks-focus');
        document.documentElement.removeAttribute('data-tvlinks-reduce-nav');
        state.selected?.removeAttribute('data-tvlinks-selected');
        state.selected?.removeAttribute('data-tvlinks-card-selected');
        state.selected = null;
        state.drawCardFrame?.();
        return null;
    }
    document.documentElement.setAttribute('data-tvlinks-focus', '');
    const horizontal = command === 'left' || command === 'right';
    const sign = command === 'left' || command === 'up' ? -1 : 1;
    const directional = ['left','right','up','down'].includes(command);
    const listing = secondSite && !location.pathname.startsWith('/video/')
        && !!document.querySelector(secondCardLink);
    const isFeedCandidate = element => !!secondCard(element)
        || !element.closest('.videos-page') && (!listing || element.closest('form,dialog[open],[role=dialog]'));
    const usable = active?.matches(selector) && visible(current) && !active.hasAttribute('data-tvlinks-section')
        && (!secondSite || isFeedCandidate(active));
    const align = usable ? point(current) : state.lastPoint || [left + width / 2, top + height / 2];
    if (command === 'initial' && usable) {
        if (isVideoCard(active)) selectElement(active, current);
        return target(active);
    }

    const movingUpFromFirstCard = firstSite && command === 'up' && active?.matches(firstThumb);
    const candidates = () => Array.from(document.querySelectorAll(selector), element => ({
        element, rect: focusRect(element)
    })).filter(({element, rect}) => {
        if (!visible(rect) || element.matches(':disabled,[aria-disabled=true],[data-tvlinks-section],[data-tvlinks-preview]')
                || element.closest('[inert],[aria-hidden=true],.middleOutstreamPlayer,.relatedOutstreamPlayer')) return false;
        if (firstSite) {
            if (movingUpFromFirstCard && element.closest(siteHeader + ',#headerWrapper,.pornhub_logo_straight')) return false;
            const card = element.closest('.videoWrapper,.videoblock,.pcVideoListItem,.js-videoListItem');
            const thumb = card?.querySelector(firstThumb);
            if (thumb && element !== thumb) return false;
        }
        if (secondSite && !isFeedCandidate(element)) return false;
        if (element.matches('[tabindex="-1"]') && !element.matches('a[href],button,video,' + playerControls)) return false;
        const style = getComputedStyle(element);
        return style.visibility === 'visible' && Number(style.opacity) !== 0 && clickPoint(element, rect);
    });
    const select = ({element, rect}) => {
        selectElement(element, rect);
        return target(element);
    };
    const pickEdge = (list, afterScroll) => {
        const edgeRank = ({rect}) => {
            const [x,y] = point(rect);
            if (!directional) return (y - top) * 2 + (x - left) * 0.1;
            const primary = horizontal ? x : y;
            const cross = horizontal ? y : x;
            const crossAnchor = horizontal ? align[1] : align[0];
            const reverse = afterScroll ? sign : -sign;
            return -reverse * primary + Math.abs(cross - crossAnchor) * 0.8;
        };
        list.sort((a,b) => edgeRank(a) - edgeRank(b));
        return list[0];
    };
    const availableSkip = firstSite && directional ? adSkip() : null;
    if (availableSkip && active !== availableSkip
            && (!usable || active?.matches('video,iframe') || active?.closest(playerArea))) {
        return select({element: availableSkip, rect: availableSkip.getBoundingClientRect()});
    }
    const nearest = (list, origin) => {
        const fromCard = isVideoCard(active);
        const [x, y] = fromCard ? [origin.left + origin.width / 2, origin.top + origin.height / 2] : point(origin);
        let best;
        let score = Infinity;
        for (const item of list) {
            const {element, rect} = item;
            if (element === active || element.contains(active) && !active.matches('video,iframe')) continue;
            const [nextX, nextY] = fromCard && isVideoCard(element)
                ? [rect.left + rect.width / 2, rect.top + rect.height / 2] : point(rect);
            const primary = sign * (horizontal ? nextX - x : nextY - y);
            if (primary <= 4) continue;
            const offset = horizontal ? Math.abs(nextY - y) : Math.abs(nextX - x);
            const gap = horizontal
                ? Math.max(0, origin.top - rect.bottom, rect.top - origin.bottom)
                : Math.max(0, origin.left - rect.right, rect.left - origin.right);
            const rank = primary + 0.75 * offset + 4 * gap;
            if (rank < score) {
                score = rank;
                best = item;
            }
        }
        return best;
    };
    const list = candidates();
    if (!usable && list.length) return select(pickEdge(list, false));
    if (usable && directional) {
        const best = nearest(list, current);
        if (best) return select(best);
    }

    if (directional) {
        for (let box = active?.parentElement || document.scrollingElement; box; box = box.parentElement) {
            const outer = box === document.scrollingElement;
            const style = getComputedStyle(box);
            const overflow = horizontal ? style.overflowX : style.overflowY;
            if (!outer && !/scroll|auto/.test(overflow)) continue;
            if (horizontal && outer) continue;
            const before = horizontal ? box.scrollLeft : box.scrollTop;
            box.scrollBy({left: horizontal ? sign * width * 0.42 : 0,
                top: horizontal ? 0 : sign * height * 0.52, behavior: 'instant'});
            const after = horizontal ? box.scrollLeft : box.scrollTop;
            if (before === after) continue;
            const available = candidates().filter(item => item.element !== active);
            const next = isVideoCard(active) ? nearest(available, focusRect(active)) : pickEdge(available, true);
            if (next) return select(next);
            return null;
        }
        if (command === 'left') return 'menu';
    }
    return null;
}
