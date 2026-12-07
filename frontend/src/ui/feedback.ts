import { ApiError } from '../api/client';
import { mustGet } from './dom';

/** French message for any error surfaced from the API client. */
export function errorMessage(err: unknown): string {
  if (err instanceof ApiError) {
    switch (err.kind) {
      case 'network':
        return 'Serveur injoignable. Vérifiez que le backend tourne sur le port 8083.';
      case 'not-found':
        return err.detail ?? 'Ressource introuvable (404).';
      case 'bad-request':
        return err.detail ?? 'Requête invalide (400).';
      case 'server':
        return `Erreur serveur (${err.status}).`;
    }
  }
  return 'Une erreur inattendue est survenue.';
}

let hideTimer: ReturnType<typeof setTimeout> | undefined;

/** Show a transient toast at the bottom of the screen. */
export function toast(message: string, level: 'error' | 'info' = 'error'): void {
  const node = mustGet('toast');
  node.textContent = message;
  node.className = `toast ${level}`;
  if (hideTimer) clearTimeout(hideTimer);
  hideTimer = setTimeout(() => node.classList.add('hidden'), 6000);
}
