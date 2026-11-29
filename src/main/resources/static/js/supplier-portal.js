/**
 * Chemical-Factory — Supplier Portal Frontend Controller
 *
 * A signed-in supplier sees its company profile and the purchase orders the factory placed
 * with it. The server decides which supplier from the login token; this page never sends a
 * supplier id, so it cannot be used to read another supplier's orders.
 */
const TOKEN_KEY = 'chemical_factory_jwt_token';
const USER_KEY = 'chemical_factory_jwt_user';
const API_BASE = '/api/v1/supplier-portal';

const STATUS_VIEW = {
    APPROVED: { label: 'Open — awaiting delivery', badge: 'badge-warning' },
    RECEIVED: { label: 'Received', badge: 'badge-success' },
    CANCELLED: { label: 'Cancelled', badge: 'badge-danger' }
};

class SupplierPortalApp {
    constructor() {
        this.orders = [];
        this.statusFilter = 'ALL';
        this.searchTerm = '';
        this.init();
    }

    async init() {
        if (!this.checkAuth()) {
            return;
        }
        this.bindEvents();
        await Promise.all([this.loadProfile(), this.loadCatalog(), this.loadOrders()]);
    }

    // ------------------------------------------------------------------ auth

    getCurrentUser() {
        try {
            return JSON.parse(localStorage.getItem(USER_KEY) || 'null');
        } catch (e) {
            return null;
        }
    }

    checkAuth() {
        const token = localStorage.getItem(TOKEN_KEY);
        const user = this.getCurrentUser();
        if (!token || !user) {
            window.location.href = '/login.html';
            return false;
        }
        if (user.role !== 'ROLE_SUPPLIER') {
            window.location.href = user.role === 'ROLE_CUSTOMER' ? '/customer-portal.html' : '/index.html';
            return false;
        }
        document.getElementById('supplierUserName').innerText = user.fullName || '';
        document.getElementById('supplierUserEmail').innerText = user.email || '';
        return true;
    }

    logout() {
        Account.logout();
    }

    async api(path) {
        const res = await fetch(`${API_BASE}${path}`, {
            headers: { 'Authorization': `Bearer ${localStorage.getItem(TOKEN_KEY)}` }
        });
        if (res.status === 401) {
            // The token is already invalid: sign out locally without calling the server.
            Account.clearSession();
            window.location.href = '/login.html';
            throw new Error('Your session has expired. Please sign in again.');
        }
        const json = await res.json().catch(() => ({}));
        if (!res.ok) {
            throw new Error(json.message || 'Request failed.');
        }
        return json.data;
    }

    // ------------------------------------------------------------------ data

    async loadProfile() {
        try {
            const s = await this.api('/profile');
            document.getElementById('supplierCompanyTitle').innerText = s.name;
            document.getElementById('profileCode').innerText = s.supplierCode || '—';
            document.getElementById('profileName').innerText = s.name || '—';
            document.getElementById('profileEmail').innerText = s.email || '—';
            document.getElementById('profilePhone').innerText = s.phone || '—';
            document.getElementById('profileAddress').innerText = s.address || '—';
        } catch (err) {
            this.showToast(err.message, 'error');
        }
    }

    async loadCatalog() {
        const tbody = document.querySelector('#catalogTable tbody');
        try {
            const entries = await this.api('/products') || [];
            tbody.innerHTML = entries.length === 0
                ? '<tr><td colspan="3" class="empty-state">No chemicals are listed for you yet.</td></tr>'
                : entries.map(e => `
                    <tr>
                        <td><strong class="mono">${this.escape(e.productCode)}</strong> — ${this.escape(e.productName)}</td>
                        <td class="mono">${this.formatMoney(e.unitPrice)} / ${this.escape(e.unit)}</td>
                        <td class="mono">${this.formatNumber(e.maxSupplyQuantity)} ${this.escape(e.unit)}</td>
                    </tr>`).join('');
        } catch (err) {
            tbody.innerHTML = `<tr><td colspan="3" class="empty-state">${this.escape(err.message)}</td></tr>`;
        }
    }

    async loadOrders() {
        try {
            this.orders = await this.api('/purchase-orders') || [];
            this.renderKpis();
            this.renderOrders();
        } catch (err) {
            this.renderMessage(err.message);
            this.showToast(err.message, 'error');
        }
    }

    // ------------------------------------------------------------------ rendering

    renderKpis() {
        const open = this.orders.filter(o => o.status === 'APPROVED');
        const openValue = open.reduce((sum, o) => sum + Number(o.totalAmount || 0), 0);
        document.getElementById('kpiTotal').innerText = this.orders.length;
        document.getElementById('kpiOpen').innerText = open.length;
        document.getElementById('kpiReceived').innerText = this.orders.filter(o => o.status === 'RECEIVED').length;
        document.getElementById('kpiOpenValue').innerText = this.formatMoney(openValue);
    }

    visibleOrders() {
        const term = this.searchTerm;
        return this.orders.filter(o =>
            (this.statusFilter === 'ALL' || o.status === this.statusFilter) &&
            (!term ||
                (o.poNumber || '').toLowerCase().includes(term) ||
                (o.productCode || '').toLowerCase().includes(term) ||
                (o.productName || '').toLowerCase().includes(term)));
    }

    renderOrders() {
        const rows = this.visibleOrders();
        if (this.orders.length === 0) {
            this.renderMessage('No purchase orders have been placed with you yet.');
            return;
        }
        if (rows.length === 0) {
            this.renderMessage('No purchase orders match the current filter.');
            return;
        }
        const tbody = document.querySelector('#poTable tbody');
        tbody.innerHTML = rows.map(o => `
            <tr>
                <td class="mono"><strong>${this.escape(o.poNumber)}</strong></td>
                <td>${this.escape(o.productName || '')}<br><span class="text-muted mono" style="font-size: 0.78rem;">${this.escape(o.productCode)}</span></td>
                <td class="mono">${this.formatNumber(o.orderedQuantity)} ${this.escape(o.unit || '')}</td>
                <td class="mono">${this.formatMoney(o.unitPrice)}</td>
                <td class="mono"><strong>${this.formatMoney(o.totalAmount)}</strong></td>
                <td>${this.formatDate(o.orderDate)}</td>
                <td>${this.formatDate(o.expectedDeliveryDate)}</td>
                <td>${this.statusBadge(o.status)}</td>
                <td><button class="btn btn-outline btn-sm" data-po-id="${Number(o.id)}">View</button></td>
            </tr>`).join('');
    }

    renderMessage(message) {
        document.querySelector('#poTable tbody').innerHTML =
            `<tr><td colspan="9" class="empty-state">${this.escape(message)}</td></tr>`;
    }

    statusBadge(status) {
        const view = STATUS_VIEW[status] || { label: status, badge: 'badge-info' };
        return `<span class="badge ${view.badge}">${this.escape(view.label)}</span>`;
    }

    async showDetail(id) {
        try {
            const o = await this.api(`/purchase-orders/${encodeURIComponent(id)}`);
            document.getElementById('poDetailTitle').innerText = `Purchase Order ${o.poNumber}`;
            const row = (label, value) =>
                `<div class="detail-row"><span>${label}</span><span>${value}</span></div>`;
            document.getElementById('poDetailBody').innerHTML = [
                row('Status', this.statusBadge(o.status)),
                row('Chemical', `${this.escape(o.productName || '')} <span class="mono text-muted">(${this.escape(o.productCode)})</span>`),
                row('Quantity', `<span class="mono">${this.formatNumber(o.orderedQuantity)} ${this.escape(o.unit || '')}</span>`),
                row('Agreed unit price', `<span class="mono">${this.formatMoney(o.unitPrice)}</span>`),
                row('Order total', `<strong class="mono">${this.formatMoney(o.totalAmount)}</strong>`),
                row('Order date', this.formatDate(o.orderDate)),
                row('Deliver by', this.formatDate(o.expectedDeliveryDate)),
                row('Notes from the factory', this.escape(o.notes || '—'))
            ].join('');
            document.getElementById('modalPoDetail').classList.add('active');
        } catch (err) {
            this.showToast(err.message, 'error');
        }
    }

    closeDetail() {
        document.getElementById('modalPoDetail').classList.remove('active');
    }

    // ------------------------------------------------------------------ events

    bindEvents() {
        document.querySelectorAll('#statusFilter button').forEach(btn => {
            btn.addEventListener('click', () => {
                document.querySelectorAll('#statusFilter button').forEach(b => b.classList.remove('active'));
                btn.classList.add('active');
                this.statusFilter = btn.dataset.status;
                this.renderOrders();
            });
        });
        document.getElementById('searchPo').addEventListener('input', e => {
            this.searchTerm = e.target.value.trim().toLowerCase();
            this.renderOrders();
        });
        document.getElementById('btnRefresh').addEventListener('click', () => this.loadOrders());
        document.querySelector('#poTable tbody').addEventListener('click', e => {
            const btn = e.target.closest('[data-po-id]');
            if (btn) {
                this.showDetail(btn.dataset.poId);
            }
        });
        document.getElementById('modalPoDetail').addEventListener('click', e => {
            if (e.target.id === 'modalPoDetail') {
                this.closeDetail();
            }
        });
    }

    // ------------------------------------------------------------------ formatting

    escape(value) {
        return String(value ?? '').replace(/[&<>"']/g, c =>
            ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }

    formatMoney(value) {
        return '₹' + Number(value || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    }

    formatNumber(value) {
        return Number(value || 0).toLocaleString('en-IN', { maximumFractionDigits: 4 });
    }

    formatDate(value) {
        if (!value) return '—';
        const d = new Date(value + 'T00:00:00');
        return isNaN(d) ? this.escape(value) : d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
    }

    showToast(message, type = 'info') {
        const container = document.getElementById('toastContainer');
        if (!container) return;
        const toast = document.createElement('div');
        toast.className = `toast toast-${type}`;
        toast.innerText = message;
        container.appendChild(toast);
        setTimeout(() => {
            toast.style.opacity = '0';
            setTimeout(() => toast.remove(), 300);
        }, 4000);
    }
}

const supplierPortal = new SupplierPortalApp();
