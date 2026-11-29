/**
 * Chemical-Factory — shared account controls for every signed-in page
 * (factory console, customer portal, supplier portal).
 *
 * Provides the global `Account`:
 *   - logout():        revokes all of the user's sessions on the server, then signs out locally.
 *   - clearSession():  signs out locally only (use when the token is already invalid, e.g. on a 401).
 *   - openChangePassword(): shows the injected "Change password" modal.
 *   - validatePassword(pw): mirrors the server's password rule; returns an error message or null.
 *
 * Everything else stays inside this closure so it cannot clash with the page scripts'
 * own top-level names (API_BASE, TOKEN_KEY, ...).
 */
(function () {
    const TOKEN_KEY = 'chemical_factory_jwt_token';
    const USER_KEY = 'chemical_factory_jwt_user';
    const AUTH_API = '/api/v1/auth';
    const MODAL_ID = 'modalChangePassword';

    const PASSWORD_HINT = 'At least 8 characters, with at least one letter and one digit.';

    function validatePassword(password) {
        const value = String(password || '');
        if (value.length < 8 || !/\p{L}/u.test(value) || !/\d/.test(value)) {
            return `Password is too weak. ${PASSWORD_HINT}`;
        }
        return null;
    }

    function clearSession() {
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(USER_KEY);
    }

    function redirectToLogin() {
        window.location.href = '/login.html';
    }

    /** Logout button: revoke every session server-side (best effort), then clear and redirect. */
    async function logout() {
        const token = localStorage.getItem(TOKEN_KEY);
        if (token) {
            try {
                await fetch(`${AUTH_API}/logout`, {
                    method: 'POST',
                    headers: { 'Authorization': `Bearer ${token}` }
                });
            } catch (e) {
                // Signing out locally must work even when the server is unreachable.
            }
        }
        clearSession();
        redirectToLogin();
    }

    /** Uses the page's own toast when it has one, so styling and timing stay consistent. */
    function notify(message, type) {
        // The page controllers are top-level `const`s on the portals, so they are not window properties.
        const pageApp = window.app
            || (typeof portal !== 'undefined' ? portal : null)
            || (typeof supplierPortal !== 'undefined' ? supplierPortal : null);
        if (pageApp && typeof pageApp.showToast === 'function') {
            pageApp.showToast(message, type);
            return;
        }
        const container = document.getElementById('toastContainer');
        if (!container) return;
        const toast = document.createElement('div');
        toast.className = `toast toast-${type}`;
        toast.textContent = message;
        container.appendChild(toast);
        setTimeout(() => {
            toast.style.opacity = '0';
            setTimeout(() => toast.remove(), 300);
        }, 4000);
    }

    // ------------------------------------------------------------------ change password modal

    function injectModal() {
        if (document.getElementById(MODAL_ID)) return;
        const overlay = document.createElement('div');
        overlay.id = MODAL_ID;
        overlay.className = 'modal-overlay';
        overlay.innerHTML = `
            <div class="modal-box" style="max-width: 460px;">
                <div class="modal-header">
                    <h3>Change Password</h3>
                    <button type="button" class="btn-close" data-account-close>&times;</button>
                </div>
                <form id="formChangePassword" novalidate>
                    <div class="modal-body">
                        <p id="acctPasswordError" class="form-error" style="display: none;"></p>
                        <div class="form-group">
                            <label for="acctCurrentPassword">Current Password <span class="required">*</span></label>
                            <input type="password" id="acctCurrentPassword" required autocomplete="current-password">
                        </div>
                        <div class="form-group">
                            <label for="acctNewPassword">New Password <span class="required">*</span></label>
                            <input type="password" id="acctNewPassword" minlength="8" required autocomplete="new-password">
                            <small class="form-hint">${PASSWORD_HINT}</small>
                        </div>
                        <div class="form-group">
                            <label for="acctConfirmPassword">Confirm New Password <span class="required">*</span></label>
                            <input type="password" id="acctConfirmPassword" minlength="8" required autocomplete="new-password">
                        </div>
                        <p class="form-hint" style="margin: 0;">Your other signed-in sessions will be signed out.</p>
                    </div>
                    <div class="modal-footer">
                        <button type="button" class="btn btn-secondary" data-account-close>Cancel</button>
                        <button type="submit" class="btn btn-primary" id="btnChangePasswordSubmit">Change Password</button>
                    </div>
                </form>
            </div>`;
        document.body.appendChild(overlay);

        overlay.addEventListener('click', e => {
            if (e.target === overlay || e.target.closest('[data-account-close]')) {
                closeChangePassword();
            }
        });
        document.addEventListener('keydown', e => {
            if (e.key === 'Escape') closeChangePassword();
        });
        document.getElementById('formChangePassword').addEventListener('submit', handleChangePassword);
    }

    function showError(message) {
        const el = document.getElementById('acctPasswordError');
        if (!el) return;
        el.textContent = message || '';
        el.style.display = message ? 'block' : 'none';
    }

    function openChangePassword() {
        injectModal();
        document.getElementById('formChangePassword').reset();
        showError(null);
        document.getElementById(MODAL_ID).classList.add('active');
        document.getElementById('acctCurrentPassword').focus();
    }

    function closeChangePassword() {
        const el = document.getElementById(MODAL_ID);
        if (el) el.classList.remove('active');
    }

    async function handleChangePassword(e) {
        e.preventDefault();
        showError(null);

        const currentPassword = document.getElementById('acctCurrentPassword').value;
        const newPassword = document.getElementById('acctNewPassword').value;
        const confirmPassword = document.getElementById('acctConfirmPassword').value;

        if (!currentPassword) {
            showError('Please enter your current password.');
            return;
        }
        const weak = validatePassword(newPassword);
        if (weak) {
            showError(weak);
            return;
        }
        if (newPassword !== confirmPassword) {
            showError('The new passwords do not match.');
            return;
        }
        if (newPassword === currentPassword) {
            showError('The new password must be different from the current one.');
            return;
        }

        const btn = document.getElementById('btnChangePasswordSubmit');
        btn.disabled = true;
        btn.textContent = 'Saving...';
        try {
            const res = await fetch(`${AUTH_API}/change-password`, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'Authorization': `Bearer ${localStorage.getItem(TOKEN_KEY)}`
                },
                body: JSON.stringify({ currentPassword, newPassword })
            });
            if (res.status === 401) {
                // The session had already ended; the token is invalid so there is nothing to revoke.
                clearSession();
                redirectToLogin();
                return;
            }
            const json = await res.json().catch(() => ({}));
            if (!res.ok) {
                throw new Error(json.message || 'Could not change the password.');
            }
            // The server revoked the old token: keep the new one or the next request would fail.
            const auth = json.data;
            if (auth && auth.accessToken) {
                localStorage.setItem(TOKEN_KEY, auth.accessToken);
                localStorage.setItem(USER_KEY, JSON.stringify(auth));
            }
            closeChangePassword();
            notify('Password changed. Other sessions have been signed out.', 'success');
        } catch (err) {
            showError(err.message);
        } finally {
            btn.disabled = false;
            btn.textContent = 'Change Password';
        }
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', injectModal);
    } else {
        injectModal();
    }

    window.Account = Object.freeze({
        logout,
        clearSession,
        openChangePassword,
        closeChangePassword,
        validatePassword,
        PASSWORD_HINT
    });
})();
