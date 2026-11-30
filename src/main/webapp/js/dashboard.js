const ledger = document.querySelector('#backup-ledger');
const metrics = document.querySelector('#ledger-metrics');
const rows = document.querySelector('#dispatch-body');
const refreshStatus = document.querySelector('#refresh-status');
const operationMessage = document.querySelector('#operation-message');
const removeDialog = document.querySelector('#remove-dialog');
const removeForm = removeDialog.querySelector('form');
const removeSubmit = removeForm.querySelector('button[type="submit"]');
let refreshPending = false;
let retryPending = false;

async function refreshLedger() {
    if (refreshPending || retryPending) return;
    refreshPending = true;
    try {
        const response = await fetch(ledger.dataset.dashboardUrl, { cache: 'no-store' });
        if (!response.ok) throw new Error('Dashboard is unavailable.');

        const page = new DOMParser().parseFromString(await response.text(), 'text/html');
        const nextMetrics = page.querySelector('#ledger-metrics[data-loaded="true"]');
        const nextRows = page.querySelector('#dispatch-body');
        if (!nextMetrics || !nextRows) throw new Error('Backup records are unavailable.');

        if (!retryPending && !removeDialog.open && !rows.contains(document.activeElement) && rows.innerHTML !== nextRows.innerHTML) {
            rows.replaceChildren(...nextRows.childNodes);
        }
        if (metrics.innerHTML !== nextMetrics.innerHTML) {
            metrics.replaceChildren(...nextMetrics.childNodes);
        }
        refreshStatus.textContent = 'Updated ' + new Date().toLocaleTimeString() + ' · Refreshes every 5 s';
    } catch {
        refreshStatus.textContent = 'Live refresh unavailable · Retrying every 5 s';
    } finally {
        refreshPending = false;
    }
}

rows.addEventListener('click', async event => {
    const removeButton = event.target.closest('[data-remove-file]');
    if (removeButton) {
        removeForm.elements.fileId.value = removeButton.dataset.removeFile;
        removeDialog.querySelector('#remove-file-name').textContent =
            removeButton.closest('tr').querySelector('.file-name').textContent;
        removeDialog.showModal();
        return;
    }

    const button = event.target.closest('[data-retry-job]');
    if (!button || retryPending) return;

    retryPending = true;
    button.disabled = true;
    operationMessage.hidden = false;
    operationMessage.textContent = 'Requesting a retry…';
    try {
        const url = new URL(ledger.dataset.retryUrl, window.location.href);
        url.searchParams.set('jobId', button.dataset.retryJob);
        const response = await fetch(url, { method: 'POST' });
        const result = await response.json();
        if (!response.ok || !result.success) throw new Error(result.error || 'Please try again.');

        operationMessage.textContent = 'Retry queued.';
    } catch (error) {
        operationMessage.textContent = 'Retry failed. ' + error.message;
        button.disabled = false;
        return;
    } finally {
        retryPending = false;
    }
    await refreshLedger();
});

removeDialog.querySelector('#cancel-remove').addEventListener('click', () => removeDialog.close());
removeForm.addEventListener('submit', event => {
    if (removeSubmit.disabled) {
        event.preventDefault();
        return;
    }
    removeSubmit.disabled = true;
    removeSubmit.textContent = 'Removing…';
});

refreshStatus.textContent = 'Refreshes every 5 s';
window.setInterval(refreshLedger, 5000);

const upload = document.querySelector('#backup-upload');
const fileInput = document.querySelector('#backup-file');
const fileDrop = document.querySelector('#file-drop');
const selection = document.querySelector('#file-selection');
const submit = upload.querySelector('button[type="submit"]');

function showSelection() {
    selection.textContent = fileInput.files.length ? ' · ' + fileInput.files[0].name : '';
}

fileInput.addEventListener('change', showSelection);
fileDrop.addEventListener('dragover', event => {
    event.preventDefault();
    fileDrop.classList.add('is-dragging');
});
fileDrop.addEventListener('dragleave', event => {
    if (!fileDrop.contains(event.relatedTarget)) fileDrop.classList.remove('is-dragging');
});
fileDrop.addEventListener('drop', event => {
    event.preventDefault();
    fileDrop.classList.remove('is-dragging');
    const files = event.dataTransfer.files;
    if (files.length > 1) {
        operationMessage.hidden = false;
        operationMessage.textContent = 'Drop one file at a time.';
        return;
    }
    if (files.length === 1) {
        fileInput.files = files;
        operationMessage.hidden = true;
        showSelection();
    }
});
submit.addEventListener('click', event => {
    if (!fileInput.files.length) {
        event.preventDefault();
        fileInput.click();
    }
});
upload.addEventListener('submit', () => {
    submit.disabled = true;
    submit.textContent = 'Staging…';
});
window.addEventListener('pageshow', () => {
    submit.disabled = false;
    submit.textContent = 'Stage file';
    if (removeDialog.open) removeDialog.close();
    removeSubmit.disabled = false;
    removeSubmit.textContent = 'Remove backup';
    showSelection();
});
