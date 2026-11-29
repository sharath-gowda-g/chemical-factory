/**
 * Chemical-Factory — Supplier Portal Frontend Controller
 *
 * A signed-in supplier sees its company profile and the purchase orders the factory placed
 * with it, accepts new orders (with a delivery date) or rejects them (with a reason), and marks
 * accepted orders as shipped. The server decides which supplier from the login token; this page never sends a
 * supplier id, so it cannot be used to read another supplier's orders.
 */
const TOKEN_KEY = 'chemical_factory_jwt_token';
const USER_KEY = 'chemical_factory_jwt_user';
const API_BASE = '/api/v1/supplier-portal';

const STATUS_VIEW = {
    SENT: { label: 'New — please answer', badge: 'badge-warning' },
    ACCEPTED: { label: 'Accepted', badge: 'badge-info' },
    SHIPPED: { label: 'Shipped', badge: 'badge-info' },
    PARTIALLY_RECEIVED: { label: 'Partly received', badge: 'badge-warning' },
    RECEIVED: { label: 'Received', badge: 'badge-success' },
    REJECTED: { label: 'Rejected by you', badge: 'badge-danger' },
    CANCELLED: { label: 'Cancelled by factory', badge: 'badge-danger' }
};

/** Status filter groups (filter button -> statuses it shows). */
const STATUS_GROUPS = {
    NEW: ['SENT'],
    OPEN: ['ACCEPTED', 'SHIPPED', 'PARTIALLY_RECEIVED'],
    RECEIVED: ['RECEIVED'],
    CLOSED: ['REJECTED', 'CANCELLED']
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

    async api(path, body) {
        const options = { headers: { 'Authorization': `Bearer ${localStorage.getItem(TOKEN_KEY)}` } };
        if (body !== undefined) {
            options.method = 'POST';
            options.headers['Content-Type'] = 'application/json';
            options.body = JSON.stringify(body);
        }
        const res = await fetch(`${API_BASE}${path}`, options);
        if (res.status === 401) {
            // The token is already invalid: sign out locally without calling the server.
            Account.clearSession();
            window.location.href = '/login.html';
            throw new Error('Your session has expired. Please sign in again.');
        }
        const json = await res.json().catch(() => ({}));
        if (!res.ok) {
            const details = json.validationErrors ? Object.values(json.validationErrors).join(' ') : '';
            throw new Error(details || json.message || 'Request failed.');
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
        const open = this.orders.filter(o => STATUS_GROUPS.OPEN.includes(o.status));
        const openValue = open.reduce((sum, o) => sum + Number(o.totalAmount || 0), 0);
        document.getElementById('kpiNew').innerText = this.orders.filter(o => o.status === 'SENT').length;
        document.getElementById('kpiOpen').innerText = open.length;
        document.getElementById('kpiReceived').innerText = this.orders.filter(o => o.status === 'RECEIVED').length;
        document.getElementById('kpiOpenValue').innerText = this.formatMoney(openValue);
    }

    visibleOrders() {
        const term = this.searchTerm;
        return this.orders.filter(o =>
            (this.statusFilter === 'ALL' || (STATUS_GROUPS[this.statusFilter] || []).includes(o.status)) &&
            (!term ||
                (o.poNumber || '').toLowerCase().includes(term) ||
                this.orderLines(o).some(l =>
                    (l.productCode || '').toLowerCase().includes(term) ||
                    (l.productName || '').toLowerCase().includes(term))));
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
                <td>${this.chemicalCell(o)}</td>
                <td class="mono">${this.quantityCell(o)}</td>
                <td class="mono">${this.unitPriceCell(o)}</td>
                <td class="mono"><strong>${this.formatMoney(o.totalAmount)}</strong></td>
                <td>${this.formatDate(o.orderDate)}</td>
                <td>${this.formatDate(o.expectedDeliveryDate)}</td>
                <td>${this.statusBadge(o.status)}</td>
                <td><button class="btn ${o.status === 'SENT' ? 'btn-primary' : 'btn-outline'} btn-sm" data-po-id="${Number(o.id)}">${o.status === 'SENT' ? 'Answer' : 'View'}</button></td>
            </tr>`).join('');
    }

    /** Lines of a purchase order; single-line responses without `lines` fall back to the legacy fields. */
    orderLines(order) {
        if (!order) return [];
        if (Array.isArray(order.lines) && order.lines.length > 0) return order.lines;
        if (order.productCode == null) return [];
        return [{
            lineNumber: 1, productCode: order.productCode, productName: order.productName,
            orderedQuantity: order.orderedQuantity, unit: order.unit, unitPrice: order.unitPrice,
            lineAmount: order.totalAmount, fullyReceived: order.status === 'RECEIVED'
        }];
    }

    chemicalCell(o) {
        const lines = this.orderLines(o);
        if (lines.length === 0) return '<span class="text-muted">—</span>';
        if (lines.length === 1) {
            const l = lines[0];
            return `${this.escape(l.productName || '')}<br><span class="text-muted mono" style="font-size: 0.78rem;">${this.escape(l.productCode)}</span>`;
        }
        const names = lines.map(l => `${l.productName || l.productCode} (${l.productCode})`).join(', ');
        const codes = lines.map(l => l.productCode).join(', ');
        return `<span title="${this.escape(names)}"><strong>${lines.length} chemicals</strong></span><br><span class="text-muted mono" style="font-size: 0.78rem;">${this.escape(codes)}</span>`;
    }

    quantityCell(o) {
        const lines = this.orderLines(o);
        if (lines.length === 0) return '—';
        if (lines.length === 1) return `${this.formatNumber(lines[0].orderedQuantity)} ${this.escape(lines[0].unit || '')}`;
        const units = new Set(lines.map(l => l.unit || ''));
        if (units.size === 1) {
            const total = lines.reduce((sum, l) => sum + Number(l.orderedQuantity || 0), 0);
            return `${this.formatNumber(total)} ${this.escape(lines[0].unit || '')} total`;
        }
        return `${lines.length} lines`;
    }

    unitPriceCell(o) {
        const lines = this.orderLines(o);
        if (lines.length === 0) return '—';
        if (lines.length === 1) return this.formatMoney(lines[0].unitPrice);
        const detail = lines.map(l => `${l.productCode}: ${this.formatMoney(l.unitPrice)}`).join('\n');
        return `<span class="text-muted" title="${this.escape(detail)}">varies</span>`;
    }

    receivedCell(line, order) {
        if (line.fullyReceived === true) return '<span class="badge badge-success">Received</span>';
        const received = Number(line.receivedQuantity || 0);
        if (received > 0) {
            return `<span class="badge badge-warning">${this.formatNumber(received)} of ${this.formatNumber(line.orderedQuantity)}</span>`;
        }
        return ['CANCELLED', 'REJECTED'].includes(order.status)
            ? '<span class="text-muted">—</span>' : '<span class="badge badge-info">Awaiting</span>';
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
            const lines = this.orderLines(o);
            const itemRows = lines.length > 1
                ? [row('Chemicals', `${lines.length} lines`)]
                : lines.map(l => [
                    row('Chemical', `${this.escape(l.productName || '')} <span class="mono text-muted">(${this.escape(l.productCode)})</span>`),
                    row('Quantity', `<span class="mono">${this.formatNumber(l.orderedQuantity)} ${this.escape(l.unit || '')}</span>`),
                    row('Agreed unit price', `<span class="mono">${this.formatMoney(l.unitPrice)}</span>`),
                    Number(l.receivedQuantity || 0) > 0
                        ? row('Received so far', `<span class="mono">${this.formatNumber(l.receivedQuantity)} of ${this.formatNumber(l.orderedQuantity)} ${this.escape(l.unit || '')}</span>`)
                        : ''
                ].join(''));
            const linesTable = lines.length > 1 ? `
                <div class="table-responsive" style="margin: 6px 0 10px 0;">
                    <table class="data-table">
                        <thead><tr><th>#</th><th>Chemical</th><th>Quantity</th><th>Unit Price</th><th>Amount</th><th>Received</th></tr></thead>
                        <tbody>
                            ${lines.map(l => `
                                <tr>
                                    <td class="mono">${this.escape(l.lineNumber)}</td>
                                    <td>${this.escape(l.productName || '')}<br><span class="text-muted mono" style="font-size: 0.78rem;">${this.escape(l.productCode)}</span></td>
                                    <td class="mono">${this.formatNumber(l.orderedQuantity)} ${this.escape(l.unit || '')}</td>
                                    <td class="mono">${this.formatMoney(l.unitPrice)}</td>
                                    <td class="mono">${this.formatMoney(l.lineAmount)}</td>
                                    <td>${this.receivedCell(l, o)}</td>
                                </tr>`).join('')}
                        </tbody>
                    </table>
                </div>` : '';
            document.getElementById('poDetailBody').innerHTML = [
                row('Status', this.statusBadge(o.status)),
                ...itemRows,
                linesTable,
                row('Order total', `<strong class="mono">${this.formatMoney(o.totalAmount)}</strong>`),
                row('Order date', this.formatDate(o.orderDate)),
                row(o.status === 'SENT' ? 'Requested delivery' : 'Deliver by', this.formatDate(o.expectedDeliveryDate)),
                o.acceptedAt ? row('Accepted on', this.formatDateTime(o.acceptedAt)) : '',
                o.shippedAt ? row('Shipped on', this.formatDateTime(o.shippedAt)) : '',
                o.shipmentReference ? row('Shipment reference', `<span class="mono">${this.escape(o.shipmentReference)}</span>`) : '',
                o.supplierNote ? row('Your note', this.escape(o.supplierNote)) : '',
                o.status === 'REJECTED' && o.rejectionReason ? row('Your reason for rejecting', this.escape(o.rejectionReason)) : '',
                o.status === 'CANCELLED' && o.cancellationReason ? row('Cancellation reason', this.escape(o.cancellationReason)) : '',
                row('Notes from the factory', this.escape(o.notes || '—'))
            ].join('');
            this.renderActions(o);
            document.getElementById('modalPoDetail').classList.add('active');
        } catch (err) {
            this.showToast(err.message, 'error');
        }
    }

    closeDetail() {
        document.getElementById('modalPoDetail').classList.remove('active');
    }

    /** What the supplier can do next: answer a new order, or mark an accepted one as shipped. */
    renderActions(o) {
        const box = document.getElementById('poActions');
        const id = Number(o.id);
        if (o.status === 'SENT') {
            const today = this.isoToday();
            const suggested = o.expectedDeliveryDate && o.expectedDeliveryDate >= today ? o.expectedDeliveryDate : today;
            box.innerHTML = `
                <div class="card" style="padding: 16px; margin-top: 16px;">
                    <h4 style="margin: 0 0 6px 0;">Accept this order</h4>
                    <p class="section-subtitle" style="margin: 0 0 10px 0;">Confirm the date you will deliver by.</p>
                    <div style="display: flex; gap: 10px; flex-wrap: wrap; align-items: flex-end;">
                        <label style="display: flex; flex-direction: column; gap: 4px;">Delivery date
                            <input type="date" id="acceptDate" min="${today}" value="${this.escape(suggested)}" required>
                        </label>
                        <label style="display: flex; flex-direction: column; gap: 4px; flex: 1; min-width: 200px;">Note (optional)
                            <input type="text" id="acceptNote" maxlength="500" placeholder="e.g. packed in 50 L drums">
                        </label>
                        <button class="btn btn-primary" data-action="accept" data-id="${id}">Accept order</button>
                    </div>
                </div>
                <div class="card" style="padding: 16px; margin-top: 12px;">
                    <h4 style="margin: 0 0 6px 0;">Can't supply it?</h4>
                    <p class="section-subtitle" style="margin: 0 0 10px 0;">Tell the factory why. They will order from another supplier.</p>
                    <div style="display: flex; gap: 10px; flex-wrap: wrap; align-items: flex-end;">
                        <label style="display: flex; flex-direction: column; gap: 4px; flex: 1; min-width: 240px;">Reason
                            <input type="text" id="rejectReason" maxlength="500" placeholder="e.g. out of stock until next month" required>
                        </label>
                        <button class="btn btn-danger" data-action="reject" data-id="${id}">Reject order</button>
                    </div>
                </div>`;
        } else if (o.status === 'ACCEPTED') {
            box.innerHTML = `
                <div class="card" style="padding: 16px; margin-top: 16px;">
                    <h4 style="margin: 0 0 6px 0;">Mark as shipped</h4>
                    <p class="section-subtitle" style="margin: 0 0 10px 0;">Let the factory know the goods are on the way.</p>
                    <div style="display: flex; gap: 10px; flex-wrap: wrap; align-items: flex-end;">
                        <label style="display: flex; flex-direction: column; gap: 4px;">Vehicle / tracking no. (optional)
                            <input type="text" id="shipReference" maxlength="200" placeholder="e.g. KA-01-AB-1234">
                        </label>
                        <label style="display: flex; flex-direction: column; gap: 4px; flex: 1; min-width: 200px;">Note (optional)
                            <input type="text" id="shipNote" maxlength="500">
                        </label>
                        <button class="btn btn-primary" data-action="ship" data-id="${id}">Mark shipped</button>
                    </div>
                </div>`;
        } else {
            box.innerHTML = '';
        }
    }

    async handleAction(button) {
        const id = button.dataset.id;
        const value = elementId => (document.getElementById(elementId)?.value || '').trim();
        let path;
        let body;
        let done;
        if (button.dataset.action === 'accept') {
            if (!value('acceptDate')) {
                this.showToast('Choose a delivery date.', 'error');
                return;
            }
            path = 'accept';
            body = { deliveryDate: value('acceptDate'), note: value('acceptNote') || null };
            done = 'Order accepted. Thank you!';
        } else if (button.dataset.action === 'reject') {
            if (!value('rejectReason')) {
                this.showToast('Please give a reason for rejecting.', 'error');
                return;
            }
            path = 'reject';
            body = { reason: value('rejectReason') };
            done = 'Order rejected. The factory has been informed.';
        } else {
            path = 'ship';
            body = { reference: value('shipReference') || null, note: value('shipNote') || null };
            done = 'Marked as shipped.';
        }
        button.disabled = true;
        try {
            await this.api(`/purchase-orders/${encodeURIComponent(id)}/${path}`, body);
            this.showToast(done, 'success');
            await this.loadOrders();
            await this.showDetail(id);
        } catch (err) {
            this.showToast(err.message, 'error');
        } finally {
            button.disabled = false;
        }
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
        document.getElementById('poActions').addEventListener('click', e => {
            const btn = e.target.closest('[data-action]');
            if (btn) {
                this.handleAction(btn);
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

    isoToday() {
        const d = new Date();
        return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    }

    formatDateTime(value) {
        if (!value) return '—';
        const d = new Date(value);
        return isNaN(d) ? this.escape(value) : d.toLocaleString('en-IN', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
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
