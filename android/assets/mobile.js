(() => {
  if (document.getElementById('codexlink-mobile')) return;
  const sheet = document.createElement('style');
  sheet.id = 'codexlink-mobile';
  sheet.textContent = `
    .thread-meta {overflow-x:auto;scrollbar-width:none}
    .thread-meta>* {flex-shrink:0;white-space:nowrap}
    .thread-meta::-webkit-scrollbar {display:none}
    .composer-hints .codexlink-photos {
      display:inline-flex;align-items:center;justify-content:center;gap:4px;flex:none;
      padding:0 9px;min-height:38px;white-space:nowrap;border:0;border-radius:10px;
      font:600 13px system-ui,sans-serif;background:#70e5c11a;color:#70e5c1
    }
    html[data-theme="light"] .composer-hints .codexlink-photos {color:#096754;background:#dcf6ee}
    .composer-hints .codexlink-photos:disabled {opacity:.45}
    .composer-hints .tool-button {flex:none;min-width:34px;min-height:38px}
    @media(max-width:420px){
      .composer-hints .composer-model-select {flex:1;min-width:0}
      .composer-hints .composer-model-select select {width:100%}
      .composer-hints .composer-model-select>svg {display:none}
      .composer-hints .execution-settings-trigger {flex:none}
    }
    @media(max-width:365px){.composer-hints .execution-settings-trigger span {display:none}}
    .login-page {overflow:auto;overscroll-behavior:contain;min-height:0;height:100%;padding:18px 0}
    .login-page .login-orbit {display:none}
    .login-page .login-panel {border-radius:24px;padding:28px;align-self:safe center}
    .login-panel .eyebrow {display:none}
    .login-panel .brand-mark {background:#70e5c1!important;color:#101822!important;width:46px;height:46px;border-radius:14px}
    .login-panel h1 {font-size:28px;line-height:1.25}
    .login-panel .login-copy {font-size:15px;line-height:1.7;margin:12px 0 25px;color:var(--soft)}
    .login-panel .login-form input {font-size:18px;letter-spacing:5px;border-radius:12px;height:50px;min-width:0}
    .login-panel .login-form input::placeholder {letter-spacing:0;font-size:15px}
    .login-panel .login-form button {height:48px;border-radius:12px;font-size:16px;margin-top:7px}
    .login-panel .login-footnote {color:var(--muted);font-size:12px;margin:20px 0 0}
    @media(max-height:550px){
      .login-page {padding:10px 0}
      .login-panel .login-copy,.login-panel .brand-mark {display:none}
      .login-page .login-panel {padding:20px 24px}
      .login-panel h1 {font-size:21px;margin-bottom:16px}
      .login-panel .login-footnote {margin-top:12px}
    }
  `;
  document.head.appendChild(sheet);
  function mountPhotos() {
    const generic = document.querySelector('.composer-hints input.attachment-input[type=file]');
    const clip = generic?.parentElement.querySelector('button[aria-label="添加图片或文件"]');
    if (!clip || clip.parentElement.querySelector('.codexlink-photos')) return;
    const photos = document.createElement('input');
    photos.type = 'file';
    photos.accept = 'image/*';
    photos.multiple = true;
    photos.hidden = true;
    photos.setAttribute('aria-label', '选择相册照片');
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'codexlink-photos';
    button.setAttribute('aria-label', '相册');
    button.innerHTML = '<svg aria-hidden="true" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="4"/><circle cx="9" cy="9" r="2"/><path d="M4 18l5-5 3 3 4-5 5 6"/></svg>相册';
    const sync = () => { button.disabled = photos.disabled = clip.disabled; };
    sync();
    new MutationObserver(sync).observe(clip, {attributes:true,attributeFilter:['disabled']});
    button.onclick = () => { if (!clip.disabled) photos.click(); };
    photos.onchange = () => {
      if (photos.files.length && !clip.disabled && generic.isConnected) {
        generic.files = photos.files;
        generic.dispatchEvent(new Event('change', {bubbles:true}));
      }
      photos.value = '';
    };
    clip.after(photos, button);
  }
  const update = () => {
    mountPhotos();
    const root = document.querySelector('.login-panel');
    if (!root || root.dataset.mobile) return;
    root.dataset.mobile = '1';
    const put = (selector, text) => {
      const label = root.querySelector(selector);
      if (label) label.textContent = text;
    };
    put('h1', 'Codex 随行');
    put('.login-copy', '继续电脑上的对话，预览项目文件。');
    put('.login-footnote', '如需更换电脑地址，请使用系统返回键。');
  };
  update();
  const root = document.getElementById('root');
  if (root) new MutationObserver(changes => {
    if (changes.some(change => change.target === root || [...change.addedNodes].some(node =>
      node.nodeType === 1 && (node.matches('.composer-hints,.composer') || node.querySelector('.composer-hints'))))) update();
  }).observe(root, {childList:true,subtree:true});
})();
