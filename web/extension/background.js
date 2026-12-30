// Runs only when the button is clicked, and reads only the tab it was clicked on.
const SITE = 'https://crochet.heckman.party/';

/** Runs in the pattern page. Selected text wins, so part of a page can be sent. */
function readPage() {
  const selected = String(getSelection()).trim();
  return selected.length > 20 ? { text: selected } : { html: document.documentElement.outerHTML.slice(0, 12_000_000) };
}

/** Runs in our own page, which checks that the message came from itself. */
function handOver(page) {
  window.postMessage({ type: 'crochet-longform-page', ...page }, location.origin);
}

async function openSite() {
  const tab = await chrome.tabs.create({ url: `${SITE}#start` });
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => finish(reject, new Error('The site did not load')), 30_000);
    function finish(how, value) {
      clearTimeout(timer);
      chrome.tabs.onUpdated.removeListener(changed);
      how(value);
    }
    function changed(id, change) {
      if (id === tab.id && change.status === 'complete') finish(resolve);
    }
    chrome.tabs.onUpdated.addListener(changed);
    // It may have finished loading before the listener was added.
    chrome.tabs.get(tab.id).then(now => { if (now.status === 'complete') finish(resolve); }, error => finish(reject, error));
  });
  return tab.id;
}

chrome.action.onClicked.addListener(async tab => {
  chrome.action.setBadgeText({ tabId: tab.id, text: '' });
  try {
    const [{ result }] = await chrome.scripting.executeScript({ target: { tabId: tab.id }, func: readPage });
    const site = await openSite();
    await chrome.scripting.executeScript({ target: { tabId: site }, func: handOver, args: [result] });
  } catch (error) {
    // Browser pages, the extension store and PDFs cannot be read.
    console.warn(error);
    chrome.action.setBadgeText({ tabId: tab.id, text: '!' });
    chrome.action.setTitle({ tabId: tab.id, title: "This page can't be read. Copy the pattern and paste it at crochet.heckman.party." });
  }
});
