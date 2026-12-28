// Da UniDown (MIT, vedi LICENSE-UNIDOWN-MIT.txt): legge un post pubblico dalla pagina di Instagram aperta.
window.__fatto = null;
(async function() {
  try {
    const out = { sjs: [], graphql: null, polaris: null, dom_media: [], title: document.title || '' };
    const scripts = document.querySelectorAll('script[data-sjs]');
    for (const sc of scripts) {
      const txt = sc.textContent || '';
      if (txt.includes('xig_polaris_media') || txt.includes('xdt_shortcode_media') || txt.includes('carousel_media')) {
        out.sjs.push(txt);
      }
    }
    if (out.sjs.length === 0) {
      let lsd = '';
      const eqmc = document.getElementById('__eqmc');
      if (eqmc && eqmc.textContent) {
        try { lsd = JSON.parse(eqmc.textContent).l || ''; } catch (e) {}
      }
      if (!lsd) {
        const m = (document.documentElement.innerHTML || '').match(/"LSD",\[\],\{"token":"([^"]+)"/);
        if (m) lsd = m[1];
      }
      const csrfM = (document.cookie || '').match(/(?:^|;\s*)csrftoken=([^;]+)/);
      const csrf = csrfM ? decodeURIComponent(csrfM[1]) : '';
      const queries = [
        {
          fname: 'PolarisLoggedOutDesktopWWWPostRootContentQuery',
          docId: '27130156389949648',
          vars: JSON.stringify({ media_id: __MEDIA__ })
        },
        {
          fname: 'PolarisPostActionLoadPostQueryQuery',
          docId: '8845758582119845',
          vars: JSON.stringify({ shortcode: __CODICE__, fetch_tagged_user_count: null, hoisted_comment_id: null, hoisted_reply_id: null })
        }
      ];
      for (const q of queries) {
        try {
          const body = new URLSearchParams({
            lsd: lsd,
            fb_api_caller_class: 'RelayModern',
            fb_api_req_friendly_name: q.fname,
            server_timestamps: 'true',
            variables: q.vars,
            doc_id: q.docId
          });
          const resp = await fetch('https://www.instagram.com/api/graphql', {
            method: 'POST',
            credentials: 'include',
            headers: {
              'Content-Type': 'application/x-www-form-urlencoded',
              'X-IG-App-ID': '936619743392459',
              'X-ASBD-ID': '359341',
              'X-IG-WWW-Claim': '0',
              'X-FB-Friendly-Name': q.fname,
              'X-FB-LSD': lsd,
              'X-CSRFToken': csrf,
              'X-Requested-With': 'XMLHttpRequest'
            },
            body: body.toString()
          });
          if (resp.ok) {
            const j = await resp.json();
            if (j && j.data) {
              out.graphql = j.data;
              break;
            }
          }
        } catch (e) {}
      }
    }
    const mediaNodes = document.querySelectorAll('article video, article img');
    for (const el of mediaNodes) {
      const src = el.currentSrc || el.getAttribute('src') || '';
      if (!src.startsWith('http')) continue;
      if (src.includes('profile_pic') || src.includes('/s150x150/') || src.includes('/s320x320/')) continue;
      out.dom_media.push({ type: el.tagName.toLowerCase() === 'video' ? 'video' : 'image', url: src });
    }
    return JSON.stringify(out);
  } catch (err) {
    return JSON.stringify({ error: String(err) });
  }
})().then(function (r) { window.__fatto = r; });
