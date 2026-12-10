const STORAGE_KEY = 'url_shortener_recent_v1';
const MAX_RECENT = 10;

const els = {
    shortenForm: document.getElementById('shorten-form'),
    longUrlInput: document.getElementById('long-url-input'),
    shortenBtn: document.getElementById('shorten-btn'),
    createError: document.getElementById('create-error'),
    createErrorText: document.getElementById('create-error-text'),
    createResult: document.getElementById('create-result'),
    createdShortLink: document.getElementById('created-short-link'),
    copyCreatedBtn: document.getElementById('copy-created-btn'),
    inspectCreatedBtn: document.getElementById('inspect-created-btn'),

    lookupForm: document.getElementById('lookup-form'),
    codeInput: document.getElementById('code-input'),
    lookupBtn: document.getElementById('lookup-btn'),
    manageError: document.getElementById('manage-error'),
    manageErrorText: document.getElementById('manage-error-text'),
    manageEmpty: document.getElementById('manage-empty'),
    managePanel: document.getElementById('manage-panel'),
    detailShortLink: document.getElementById('detail-short-link'),
    copyDetailBtn: document.getElementById('copy-detail-btn'),
    detailAccessCount: document.getElementById('detail-access-count'),
    refreshStatsBtn: document.getElementById('refresh-stats-btn'),
    detailCreatedAt: document.getElementById('detail-created-at'),
    detailUpdatedAt: document.getElementById('detail-updated-at'),

    updateForm: document.getElementById('update-form'),
    updateUrlInput: document.getElementById('update-url-input'),
    updateBtn: document.getElementById('update-btn'),
    deleteBtn: document.getElementById('delete-btn'),

    recentList: document.getElementById('recent-list'),
    recentEmpty: document.getElementById('recent-empty'),
    clearHistoryBtn: document.getElementById('clear-history-btn'),
    toast: document.getElementById('toast'),
};

let activeCode = null;
let lastLoadedUrl = '';
let lastCreatedCode = null;
let pendingDeleteConfirm = false;
let latestLookupId = 0;
let toastTimer = null;

function shortUrlFor(code) {
    return `${window.location.origin}/shorten/${encodeURIComponent(code)}`;
}

function formatDate(isoString) {
    if (!isoString) return '—';
    return new Date(isoString).toLocaleString(undefined, {
        dateStyle: 'medium',
        timeStyle: 'short',
    });
}

function showToast(message) {
    clearTimeout(toastTimer);
    els.toast.textContent = message;
    els.toast.classList.remove('opacity-0', 'translate-y-2');
    els.toast.classList.add('opacity-100', 'translate-y-0');
    toastTimer = setTimeout(() => {
        els.toast.classList.add('opacity-0', 'translate-y-2');
        els.toast.classList.remove('opacity-100', 'translate-y-0');
    }, 2200);
}

function showError(containerEl, textEl, message) {
    textEl.textContent = message;
    containerEl.classList.remove('hidden');
    containerEl.classList.add('flex');
}

function hideError(containerEl, textEl) {
    textEl.textContent = '';
    containerEl.classList.add('hidden');
    containerEl.classList.remove('flex');
}

async function extractErrorMessage(response) {
    try {
        const body = await response.json();
        if (body.fieldErrors && Object.keys(body.fieldErrors).length > 0) {
            return Object.values(body.fieldErrors).join(', ');
        }
        return body.message || `Request failed (${response.status})`;
    } catch {
        return `Request failed (${response.status})`;
    }
}

async function copyToClipboard(text, buttonEl) {
    try {
        await navigator.clipboard.writeText(text);
        if (buttonEl) {
            const original = buttonEl.textContent;
            buttonEl.textContent = 'Copied!';
            setTimeout(() => {
                buttonEl.textContent = original;
            }, 1500);
        }
        showToast('Copied short URL to clipboard');
    } catch {
        showToast('Could not copy to clipboard');
    }
}

function loadRecent() {
    try {
        const raw = localStorage.getItem(STORAGE_KEY);
        const parsed = raw ? JSON.parse(raw) : [];
        if (!Array.isArray(parsed)) return [];
        return parsed.filter((item) => item && typeof item.shortCode === 'string' && typeof item.url === 'string');
    } catch {
        return [];
    }
}

function saveRecent(items) {
    try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(items.slice(0, MAX_RECENT)));
    } catch {
        // Ignore storage write failures (e.g. disabled storage or quota exceeded)
    }
}

function clearRecentStorage() {
    try {
        localStorage.removeItem(STORAGE_KEY);
    } catch {
        // Ignore storage errors
    }
}

function addRecentItem(record) {
    const items = loadRecent().filter((item) => item.shortCode !== record.shortCode);
    items.unshift({
        shortCode: record.shortCode,
        url: record.url,
        createdAt: record.createdAt,
    });
    saveRecent(items);
    renderRecent();
}

function removeRecentItem(code) {
    const items = loadRecent().filter((item) => item.shortCode !== code);
    saveRecent(items);
    renderRecent();
}

function renderRecent() {
    const items = loadRecent();
    els.recentList.innerHTML = '';

    if (items.length === 0) {
        els.recentEmpty.classList.remove('hidden');
        els.clearHistoryBtn.classList.add('hidden');
        return;
    }

    els.recentEmpty.classList.add('hidden');
    els.clearHistoryBtn.classList.remove('hidden');

    for (const item of items) {
        const isActive = item.shortCode === activeCode;
        const li = document.createElement('li');
        li.className = `group flex items-center justify-between gap-3 rounded-xl px-2.5 py-3 transition ${
            isActive ? 'bg-zinc-100/90' : 'hover:bg-zinc-50'
        }`;

        const info = document.createElement('button');
        info.type = 'button';
        info.className = 'min-w-0 flex-1 cursor-pointer rounded-lg text-left focus:outline-none focus-visible:ring-2 focus-visible:ring-zinc-900';
        info.addEventListener('click', () => {
            els.codeInput.value = item.shortCode;
            lookupCode(item.shortCode);
        });

        const topRow = document.createElement('div');
        topRow.className = 'flex items-center gap-2';

        const codeBadge = document.createElement('span');
        codeBadge.className = 'font-mono text-xs font-semibold text-zinc-900';
        codeBadge.textContent = `/${item.shortCode}`;

        topRow.appendChild(codeBadge);

        const targetUrl = document.createElement('p');
        targetUrl.className = 'mt-0.5 truncate text-xs text-zinc-500';
        targetUrl.textContent = item.url;

        info.append(topRow, targetUrl);

        const actions = document.createElement('div');
        actions.className = 'flex shrink-0 items-center gap-1';

        const copyBtn = document.createElement('button');
        copyBtn.type = 'button';
        copyBtn.title = 'Copy short URL';
        copyBtn.className = 'rounded-lg border border-zinc-200 bg-white px-2.5 py-1 text-xs font-medium text-zinc-700 shadow-2xs transition hover:bg-zinc-50';
        copyBtn.textContent = 'Copy';
        copyBtn.addEventListener('click', (e) => {
            e.stopPropagation();
            copyToClipboard(shortUrlFor(item.shortCode), copyBtn);
        });

        const openLink = document.createElement('a');
        openLink.href = shortUrlFor(item.shortCode);
        openLink.target = '_blank';
        openLink.rel = 'noopener noreferrer';
        openLink.title = 'Open short link';
        openLink.className = 'rounded-lg p-1.5 text-zinc-400 transition hover:bg-zinc-200/60 hover:text-zinc-900';
        openLink.innerHTML = `<svg class="h-3.5 w-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2"><path stroke-linecap="round" stroke-linejoin="round" d="M10 6H6a2 2 0 00-2 2v10a2 2 0 002 2h10a2 2 0 002-2v-4M14 4h6m0 0v6m0-6L10 14" /></svg>`;

        actions.append(copyBtn, openLink);
        li.append(info, actions);
        els.recentList.appendChild(li);
    }
}

function resetDeleteState() {
    pendingDeleteConfirm = false;
    els.deleteBtn.textContent = 'Delete';
}

function renderDetails(data) {
    const isSameLink = data.shortCode === activeCode;
    const hasUnsavedEdit = isSameLink && els.updateUrlInput.value !== lastLoadedUrl;

    activeCode = data.shortCode;
    lastLoadedUrl = data.url;
    resetDeleteState();
    els.deleteBtn.disabled = false;

    const fullShortUrl = shortUrlFor(data.shortCode);
    els.detailShortLink.href = fullShortUrl;
    els.detailShortLink.textContent = `/shorten/${data.shortCode}`;
    els.detailAccessCount.textContent = String(data.accessCount);
    els.detailCreatedAt.textContent = formatDate(data.createdAt);
    els.detailUpdatedAt.textContent = formatDate(data.updatedAt);
    if (!hasUnsavedEdit) {
        els.updateUrlInput.value = data.url;
    }

    els.manageEmpty.classList.add('hidden');
    els.managePanel.classList.remove('hidden');
    renderRecent();
}

async function lookupCode(code) {
    const trimmed = code.trim();
    if (!trimmed) return;

    const requestId = ++latestLookupId;
    hideError(els.manageError, els.manageErrorText);
    els.lookupBtn.disabled = true;

    try {
        const res = await fetch(`/shorten/${encodeURIComponent(trimmed)}/stats`);
        if (requestId !== latestLookupId) return;

        if (!res.ok) {
            els.managePanel.classList.add('hidden');
            els.manageEmpty.classList.remove('hidden');
            activeCode = null;
            lastLoadedUrl = '';
            renderRecent();
            showError(els.manageError, els.manageErrorText, await extractErrorMessage(res));
            return;
        }
        const data = await res.json();
        if (requestId !== latestLookupId) return;
        renderDetails(data);
    } catch {
        if (requestId !== latestLookupId) return;
        showError(els.manageError, els.manageErrorText, 'Network error while looking up short code.');
    } finally {
        if (requestId === latestLookupId) {
            els.lookupBtn.disabled = false;
        }
    }
}

els.shortenForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    hideError(els.createError, els.createErrorText);
    els.createResult.classList.add('hidden');
    els.shortenBtn.disabled = true;

    try {
        const res = await fetch('/shorten', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ url: els.longUrlInput.value.trim() }),
        });

        if (!res.ok) {
            showError(els.createError, els.createErrorText, await extractErrorMessage(res));
            return;
        }

        const data = await res.json();
        lastCreatedCode = data.shortCode;
        const fullUrl = shortUrlFor(data.shortCode);

        els.createdShortLink.href = fullUrl;
        els.createdShortLink.textContent = fullUrl;
        els.createResult.classList.remove('hidden');
        els.longUrlInput.value = '';

        addRecentItem(data);
        showToast('Short link created');
    } catch {
        showError(els.createError, els.createErrorText, 'Network error while creating short link.');
    } finally {
        els.shortenBtn.disabled = false;
    }
});

els.copyCreatedBtn.addEventListener('click', () => {
    if (lastCreatedCode) {
        copyToClipboard(shortUrlFor(lastCreatedCode), els.copyCreatedBtn);
    }
});

els.inspectCreatedBtn.addEventListener('click', () => {
    if (lastCreatedCode) {
        els.codeInput.value = lastCreatedCode;
        lookupCode(lastCreatedCode);
    }
});

els.lookupForm.addEventListener('submit', (e) => {
    e.preventDefault();
    lookupCode(els.codeInput.value);
});

els.copyDetailBtn.addEventListener('click', () => {
    if (activeCode) {
        copyToClipboard(shortUrlFor(activeCode), els.copyDetailBtn);
    }
});

els.refreshStatsBtn.addEventListener('click', () => {
    if (activeCode) {
        lookupCode(activeCode);
        showToast('Stats refreshed');
    }
});

els.updateForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!activeCode) return;

    hideError(els.manageError, els.manageErrorText);
    els.updateBtn.disabled = true;

    try {
        const res = await fetch(`/shorten/${encodeURIComponent(activeCode)}`, {
            method: 'PUT',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ url: els.updateUrlInput.value.trim() }),
        });

        if (!res.ok) {
            showError(els.manageError, els.manageErrorText, await extractErrorMessage(res));
            return;
        }

        const updated = await res.json();
        lastLoadedUrl = updated.url;
        els.updateUrlInput.value = updated.url;
        els.detailUpdatedAt.textContent = formatDate(updated.updatedAt);
        addRecentItem(updated);
        showToast('Destination URL updated');
    } catch {
        showError(els.manageError, els.manageErrorText, 'Network error while updating URL.');
    } finally {
        els.updateBtn.disabled = false;
    }
});

els.deleteBtn.addEventListener('click', async () => {
    if (!activeCode) return;

    if (!pendingDeleteConfirm) {
        pendingDeleteConfirm = true;
        els.deleteBtn.textContent = 'Confirm?';
        return;
    }

    const codeToDelete = activeCode;
    hideError(els.manageError, els.manageErrorText);
    els.deleteBtn.disabled = true;

    try {
        const res = await fetch(`/shorten/${encodeURIComponent(codeToDelete)}`, {
            method: 'DELETE',
        });

        if (!res.ok) {
            if (activeCode === codeToDelete) {
                showError(els.manageError, els.manageErrorText, await extractErrorMessage(res));
                resetDeleteState();
            }
            return;
        }

        removeRecentItem(codeToDelete);
        if (activeCode === codeToDelete) {
            activeCode = null;
            lastLoadedUrl = '';
            els.codeInput.value = '';
            els.managePanel.classList.add('hidden');
            els.manageEmpty.classList.remove('hidden');
            resetDeleteState();
        }
        showToast(`Deleted /${codeToDelete}`);
    } catch {
        if (activeCode === codeToDelete) {
            showError(els.manageError, els.manageErrorText, 'Network error while deleting link.');
            resetDeleteState();
        }
    } finally {
        if (activeCode === codeToDelete) {
            els.deleteBtn.disabled = false;
        }
    }
});

els.clearHistoryBtn.addEventListener('click', () => {
    clearRecentStorage();
    renderRecent();
    showToast('Recent history cleared');
});

renderRecent();
