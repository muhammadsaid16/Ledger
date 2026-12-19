import React from 'react';
import ReactDOM from 'react-dom/client';
import { initializeNativeStore, isNativeLedger } from './nativeStore';
import './index.css';

async function start() {
  await initializeNativeStore();
  const { default: App } = await import('./App');
  ReactDOM.createRoot(document.getElementById('root')!).render(
    <React.StrictMode><App /></React.StrictMode>
  );
}

if (isNativeLedger) document.documentElement.dataset.native = 'true';
start().catch(error => {
  console.error('Could not open Ledger:', error);
  const root = document.getElementById('root')!;
  const message = document.createElement('p');
  message.textContent = 'Could not open your saved data. Please reopen Ledger to retry. Your Android records have not been cleared.';
  message.style.cssText = 'padding:32px;max-width:480px;margin:auto;font:16px/1.6 sans-serif';
  const retry = document.createElement('button');
  retry.textContent = 'Retry';
  retry.style.cssText = 'margin:0 32px;padding:12px 24px;min-height:48px';
  retry.onclick = () => window.location.reload();
  root.replaceChildren(message, retry);
});
