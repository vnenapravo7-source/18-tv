const assert = require('node:assert/strict');
const fs = require('node:fs');
const { chromium } = require('playwright');

(async () => {
    const browser = await chromium.launch({
        executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE,
        headless: true,
        args: ['--disable-background-networking'],
    });
    try {
        const page = await browser.newPage({ viewport: { width: 900, height: 600 } });
        await page.route('https://ew.phncdn.com/tvlinks-test.mp4', async route => {
            await new Promise(resolve => setTimeout(resolve, 750));
            await route.abort().catch(() => {});
        });
        await page.setContent(`<header><nav id="navigation"><a href="#section">Section</a></nav>
            <input id="search" aria-label="Search"></header><button id="a">First</button><button id="b">Second</button>
            <section class="plyr" style="transform:translateZ(0)"><video style="width:400px;height:220px"></video>
            <div class="plyr__controls"><button id="native-full" data-plyr="fullscreen">Full screen</button></div></section>
            <input id="login"><div><a id="card" href="#video" data-webm="https://ew.phncdn.com/tvlinks-test.mp4"><img width="220" height="120" alt="Preview"></a></div>
            <div style="height:1100px"></div><button id="far">Far</button>
            <div id="ad" class="toast" style="position:fixed;right:5px;bottom:15px;width:210px;height:80px">Бонус 1xBET</div>`);
        const remote = fs.readFileSync('app/src/main/assets/remote.js', 'utf8');
        await page.addScriptTag({ content: remote });
        const command = name => page.evaluate(name => tvRemote(name), name);
        const active = () => page.evaluate(() => document.activeElement.id);
        await command('prepare');
        assert.deepEqual(await command('sections'), ['Section']);
        assert.equal(await page.locator('#navigation').isVisible(), false);
        assert.equal(await page.locator('#search').isVisible(), true);
        await command('section:0');
        assert.equal(await page.evaluate(() => location.hash), '#section');
        await page.locator('#a').focus();
        await command('right');
        assert.equal(await active(), 'b');
        const [x, y] = await command('ok');
        assert.equal(await page.evaluate(([x, y]) => document.elementFromPoint(x, y).id, [x, y]), 'b');
        await page.locator('#login').focus();
        assert.equal(await active(), 'login');
        await command('clear');
        await page.locator('#card').focus();
        const [previewX, previewY] = await command('initial');
        await page.locator('#card').evaluate(card => card.addEventListener('mouseenter', () => { card.dataset.preview = 'started'; }));
        await page.mouse.move(previewX, previewY);
        assert.equal(await page.locator('#card').getAttribute('data-preview'), 'started');
        await command('preview');
        assert.equal(await page.locator('video[data-tvlinks-preview]').getAttribute('src'),
            'https://ew.phncdn.com/tvlinks-test.mp4');
        await command('stopPreview');
        assert.equal(await page.locator('video[data-tvlinks-preview]').count(), 0);
        await command('adsOn');
        assert.equal(await page.locator('#ad').isVisible(), false);
        await command('adsOff');
        assert.equal(await page.locator('#ad').isVisible(), true);
        const [fullX, fullY] = await command('fullscreen');
        await page.mouse.click(fullX, fullY);
        await page.waitForFunction(() => document.fullscreenElement?.classList.contains('plyr'));
        await page.evaluate(() => document.exitFullscreen());
        await page.locator('.plyr__controls').evaluate(controls => {
            const skip = document.createElement('button');
            skip.textContent = 'Пропустить рекламу';
            skip.addEventListener('click', () => skip.remove());
            controls.append(skip);
            const video = document.querySelector('video');
            Object.defineProperty(video, 'duration', {value: 160});
        });
        assert.ok((await command('playback'))[4]);
        assert.equal(await command('skipAd'), true);
        assert.equal((await command('seek:45'))[0], 45);
        assert.equal((await command('forward'))[0], 55);
        await page.locator('#far').focus();
        await command('clear');
        await command('initial');
        const before = await page.evaluate(() => scrollY);
        await command('up');
        assert.ok(await page.evaluate(() => scrollY) < before);
        await page.route('https://rt.pornhub.com/tvlinks-test', route => route.fulfill({
            contentType: 'text/html',
            body: '<div class="mgp_container"><video class="player-html5" width="400" height="250"></video>'
                + '<button aria-label="Play video" onclick="this.dataset.started=1">Play</button></div>',
        }));
        await page.goto('https://rt.pornhub.com/tvlinks-test');
        await page.addScriptTag({content:remote});
        const [playX, playY, , , activation] = await command('media');
        assert.equal(activation, 'activate');
        await page.mouse.click(playX,playY);
        assert.equal(await page.locator('button').getAttribute('data-started'), '1');
        await page.route('https://rt.pornhub.com/tvlinks-cards', route => route.fulfill({
            contentType: 'text/html',
            body: '<div class="videoWrapper"><a class="imageLink" style="display:contents" href="/view_video.php?viewkey=test">'
                + '<img id="image" width="220" height="120"></a></div>',
        }));
        await page.goto('https://rt.pornhub.com/tvlinks-cards');
        await page.addScriptTag({content:remote});
        await command('initial');
        const frame = page.locator('[data-tvlinks-card-frame]');
        assert.deepEqual(await frame.boundingBox(), await page.locator('#image').boundingBox());
        await command('clear');
        assert.equal(await frame.isVisible(), false);
        await page.route('https://rt.pornhub.com/tvlinks-header', route => route.fulfill({
            contentType: 'text/html',
            body: '<header style="position:fixed;top:230px;left:8px"><a id="heading" href="/">Site title</a></header>'
                + '<div class="videoWrapper" style="padding-top:60px"><a id="upper" class="imageLink" href="/view_video.php?viewkey=test-upper">'
                + '<img width="220" height="120"></a></div>'
                + '<div class="videoWrapper" style="margin-top:100px"><a id="lower" class="imageLink" href="/view_video.php?viewkey=test-lower">'
                + '<img width="220" height="120"></a></div>',
        }));
        await page.goto('https://rt.pornhub.com/tvlinks-header');
        await page.addScriptTag({content:remote});
        await page.locator('#lower').focus();
        await command('initial');
        await command('up');
        assert.equal(await active(), 'upper');
        await page.route('https://sex-studentki.live/tvlinks-cards', route => route.fulfill({
            contentType: 'text/html',
            body: '<style>body{margin:0;min-height:1800px}.videos-page{padding-top:450px}.video{height:120px}'
                + '#ad-button{display:block;height:220px}#sort{position:fixed;top:5px;left:400px}</style>'
                + '<button id="sort">Sort</button><div class="videos-page"><div class="video trailer">'
                + '<a id="first" href="/video/test-first" onclick="event.preventDefault()"><video width="220" height="115"></video></a>'
                + '<a href="/tag/test">Tag</a></div><button id="ad-button">Ad</button><div class="video trailer" style="overflow:hidden">'
                + '<a id="second" href="/video/test-second" onclick="event.preventDefault()"><img width="220" height="115"></a></div></div>',
        }));
        await page.route('https://sex-studentki.live/video/test-first', route => route.fulfill({body:'watch page'}));
        await page.goto('https://sex-studentki.live/tvlinks-cards');
        await page.addScriptTag({content:remote});
        await command('initial');
        assert.equal(await active(), 'first');
        await command('down');
        assert.equal(await active(), 'second');
        assert.ok((await page.locator('#first video').boundingBox()).y < 0);
        await command('up');
        assert.equal(await active(), 'first');
        const centered = await page.locator('#first video').boundingBox();
        assert.ok(Math.abs(centered.y + centered.height / 2 - 300) < 2);
        assert.deepEqual(await frame.boundingBox(), centered);
        assert.deepEqual(await frame.evaluate(ring => ['Top','Right','Bottom','Left'].map(side =>
            getComputedStyle(ring)['border' + side + 'Width'])), ['3px','3px','3px','3px']);
        await Promise.all([page.waitForURL('**/video/test-first'), command('ok')]);
        console.log('Site sections, focus, upward scroll, ad switch, ad skip, seek, preview and real fullscreen passed.');
    } finally {
        await browser.close();
    }
})().catch(error => {
    console.error(error);
    process.exitCode = 1;
});
