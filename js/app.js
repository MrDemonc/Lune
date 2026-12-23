/**
 * LUNE WEB - JavaScript
 * Theme switcher (Lune Purple), GitHub API release loader,
 * Smooth Animated Canvas Waves, and Donation Clipboard handler.
 */

(() => {
  'use strict';

  const root = document.documentElement;
  const $ = (id) => document.getElementById(id);

  /* ==========================================================================
     1. THEME SWITCHER (Light / Dark)
     ========================================================================== */
  const storage = {
    get(key) {
      try { return localStorage.getItem(key); } catch { return null; }
    },
    set(key, value) {
      try { localStorage.setItem(key, value); } catch {}
    }
  };

  let waveColors = [];
  const readWaveColors = () => {
    const style = getComputedStyle(root);
    waveColors = [1, 2, 3].map((n) => style.getPropertyValue(`--wave-color-${n}`).trim());
  };

  const setTheme = (theme) => {
    root.dataset.theme = theme;
    readWaveColors();
  };

  // Initialize theme
  const systemLight = window.matchMedia('(prefers-color-scheme: light)');
  setTheme(storage.get('lune_theme') || (systemLight.matches ? 'light' : 'dark'));

  // Toggle theme button
  $('theme-toggle').addEventListener('click', () => {
    const theme = root.dataset.theme === 'dark' ? 'light' : 'dark';
    storage.set('lune_theme', theme);
    setTheme(theme);
  });

  // Listen to system changes if user hasn't overridden
  systemLight.addEventListener('change', (event) => {
    if (!storage.get('lune_theme')) setTheme(event.matches ? 'light' : 'dark');
  });

  const tabs = [...document.querySelectorAll('.platform-tab')];

  const selectPlatform = (platform) => {
    tabs.forEach((tab) => {
      const selected = tab.dataset.platform === platform;
      tab.setAttribute('aria-selected', selected);
      tab.tabIndex = selected ? 0 : -1;
      $(`panel-${tab.dataset.platform}`).hidden = !selected;
    });
    document.querySelectorAll('[data-only]').forEach((el) => {
      el.hidden = el.dataset.only !== platform;
    });
  };

  tabs.forEach((tab, index) => {
    tab.addEventListener('click', () => {
      selectPlatform(tab.dataset.platform);
      history.replaceState(null, '', `#${tab.dataset.platform}`);
    });
    tab.addEventListener('keydown', (event) => {
      if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return;
      const next = tabs[(index + 1) % tabs.length];
      next.focus();
      next.click();
    });
  });

  const applyHash = () => {
    const hash = location.hash.slice(1);
    if (hash === 'ios' || hash === 'android') selectPlatform(hash);
  };

  selectPlatform(/iPhone|iPad|iPod/.test(navigator.userAgent) ? 'ios' : 'android');
  applyHash();
  window.addEventListener('hashchange', applyHash);

  /* ==========================================================================
     2. GITHUB RELEASES DYNAMIC FETCHER (English format)
     ========================================================================== */
  const ANDROID_REPO = 'MrDemonc/Lune';
  const IOS_REPOS = ['desukia/Lune', 'MrDemonc/Lune'];
  const releaseCache = new Map();

  const getJSON = async (url) => {
    try {
      const response = await fetch(url);
      return response.ok ? await response.json() : null;
    } catch {
      return null;
    }
  };

  const getReleases = (repo) => {
    if (!releaseCache.has(repo)) {
      releaseCache.set(repo, getJSON(`https://api.github.com/repos/${repo}/releases?per_page=30`));
    }
    return releaseCache.get(repo);
  };

  const findRelease = async (repo, extension) => {
    for (const release of (await getReleases(repo)) || []) {
      if (release.draft || release.prerelease) continue;
      const asset = release.assets.find((item) => item.name.endsWith(extension));
      if (asset) return { release, asset };
    }
    return null;
  };

  const parseNotes = (body = '') => {
    const lines = body.split('\n').map((line) => line.trim()).filter(Boolean);
    const bullets = lines.filter((line) => /^[-*•]\s/.test(line));
    return (bullets.length ? bullets : lines.filter((line) => !/^[#<>|`]/.test(line)))
      .map((line) => line
        .replace(/^[-*•]\s+/, '')
        .replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
        .replace(/\*\*|`/g, ''));
  };

  const element = (tag, props = {}, children = []) => {
    const node = Object.assign(document.createElement(tag), props);
    node.append(...children);
    return node;
  };

  const showRelease = (platform, { release, asset }) => {
    // 1. Version tag
    const version = release.tag_name.replace(/^v/, '');
    $(`${platform}-version`).textContent = `v${version}`;

    // 2. Published Date
    const date = $(`${platform}-date`);
    date.dateTime = release.published_at;
    date.textContent = new Date(release.published_at).toLocaleDateString('en-US', { dateStyle: 'long' });

    // 3. Release Notes bullets
    const notes = parseNotes(release.body);
    if (notes.length) {
      $(`${platform}-notes`).replaceChildren(...notes.map((text) => element('li', { textContent: text })));
    }

    // 4. Direct download link and size
    $(`${platform}-download`).href = asset.browser_download_url;
    $(`${platform}-size`).textContent = `Direct download (${(asset.size / 1048576).toFixed(1)} MB)`;
  };

  const loadReleases = async () => {
    const android = await findRelease(ANDROID_REPO, '.apk');
    if (android) showRelease('android', android);

    for (const repo of IOS_REPOS) {
      const ios = await findRelease(repo, '.ipa');
      if (ios) return showRelease('ios', ios);
    }
  };

  /* Dynamic GitHub Contributors Fetcher */
  const contributorCard = ({ login, url, avatar, role, badge }) =>
    element('a', { href: url, target: '_blank', rel: 'noopener noreferrer', className: 'contributor-card' }, [
      element('img', { src: avatar, alt: login, className: 'contributor-avatar', loading: 'lazy' }),
      element('div', { className: 'contributor-details' }, [
        element('span', { className: 'contributor-name', textContent: login }),
        element('span', { className: `contributor-role-badge ${badge || ''}`, textContent: role })
      ])
    ]);

  const loadContributors = async () => {
    const contributors = await getJSON(`https://api.github.com/repos/${ANDROID_REPO}/contributors`);
    if (!Array.isArray(contributors) || !contributors.length) return;

    // 1. MrDemonc (Creator)
    const creator = contributorCard({
      login: 'MrDemonc',
      url: 'https://github.com/MrDemonc',
      avatar: 'https://avatars.githubusercontent.com/u/182368138?v=4',
      role: 'Creator & Lead Dev',
      badge: 'badge-creator'
    });
    // 2. Desukia (Design & IOS maintainer)
    const design = contributorCard({
      login: 'Desukia',
      url: 'https://github.com/desukia',
      avatar: 'https://avatars.githubusercontent.com/u/204925243?v=4',
      role: 'Design & IOS maintainer',
      badge: 'badge-design'
    });
    // 3. All other contributors
    const others = contributors
      .filter(({ login }) => !['mrdemonc', 'desukia'].includes(login.toLowerCase()))
      .map(({ login, html_url, avatar_url }) =>
        contributorCard({ login, url: html_url, avatar: avatar_url, role: 'Contributor' }));

    // Clear static list to render fresh data from API + Desukia UX credit
    $('contributors-list').replaceChildren(creator, design, ...others);
  };

  loadReleases();
  loadContributors();

  /* ==========================================================================
     3. MONERO COPY TO CLIPBOARD & TOAST
     ========================================================================== */
  const toast = $('toast');
  let toastTimer;

  $('copy-monero-btn').addEventListener('click', async () => {
    const address = $('monero-address').value;
    try {
      await navigator.clipboard.writeText(address);
      toast.classList.add('show');
      clearTimeout(toastTimer);
      toastTimer = setTimeout(() => toast.classList.remove('show'), 3200);
    } catch {
      prompt('Monero address (Ctrl+C to copy):', address);
    }
  });

  /* ==========================================================================
     4. ANIMATED WAVE CANVAS (Purple sinusoidal waves)
     ========================================================================== */
  const canvas = $('wave-canvas');
  const ctx = canvas.getContext('2d');
  // Wave configurations [frequency, amplitude, speed, yOffsetPercent]
  const waves = [
    { freq: 0.0035, amp: 45, speed: 0.015, offset: 0.68 },
    { freq: 0.0055, amp: 35, speed: -0.02, offset: 0.72 },
    { freq: 0.0025, amp: 55, speed: 0.012, offset: 0.76 }
  ];
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  let step = 0;

  const resize = () => {
    canvas.width = window.innerWidth;
    canvas.height = window.innerHeight;
  };

  const draw = () => {
    const { width, height } = canvas;
    ctx.clearRect(0, 0, width, height);
    if (!reducedMotion.matches) step += 1;

    waves.forEach(({ freq, amp, speed, offset }, index) => {
      ctx.fillStyle = waveColors[index];
      ctx.beginPath();
      ctx.moveTo(0, height);
      for (let x = 0; x <= width + 10; x += 10) {
        ctx.lineTo(x, height * offset
          + Math.sin(x * freq + step * speed * 2) * amp
          + Math.cos(x * freq * 0.5 + step * speed) * amp * 0.4);
      }
      ctx.lineTo(width, height);
      ctx.fill();
    });

    requestAnimationFrame(draw);
  };

  window.addEventListener('resize', resize);
  resize();
  draw();
})();
