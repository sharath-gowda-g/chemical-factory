/**
 * Chemical-Factory — Customer Procurement Portal Frontend Controller
 */
class CustomerPortalApp {
    constructor() {
        this.products = [];
        this.myOrders = [];
        this.myInvoices = [];
        this.init();
    }

    async init() {
        if (!this.checkAuth()) {
            return;
        }
        this.bindEvents();
        await Promise.all([this.loadCatalog(), this.loadMyOrders(), this.loadMyInvoices()]);
    }

    getAuthToken() {
        return localStorage.getItem('chemical_factory_jwt_token');
    }

    getCurrentUser() {
        try {
            return JSON.parse(localStorage.getItem('chemical_factory_jwt_user') || 'null');
        } catch (e) { return null; }
    }

    checkAuth() {
        const token = this.getAuthToken();
        const user = this.getCurrentUser();

        if (!token || !user) {
            window.location.href = '/login.html';
            return false;
        }

        // If a manufacturer navigates to customer portal, redirect to operations
        if (user.role === 'ROLE_MANUFACTURER' || user.role === 'ROLE_ADMIN') {
            window.location.href = '/index.html';
            return false;
        }
        if (user.role === 'ROLE_SUPPLIER') {
            window.location.href = '/supplier-portal.html';
            return false;
        }

        this.applyUserProfile(user);
        return true;
    }

    applyUserProfile(user) {
        const loggedInInfo = document.getElementById('customerLoggedInInfo');
        const nameDisplay = document.getElementById('customerNameDisplay');
        const emailDisplay = document.getElementById('customerEmailDisplay');
        const logoutBtn = document.getElementById('btnCustomerLogout');
        const changePasswordBtn = document.getElementById('btnCustomerChangePassword');

        if (loggedInInfo) loggedInInfo.style.display = 'block';
        if (logoutBtn) logoutBtn.style.display = 'inline-block';
        if (changePasswordBtn) changePasswordBtn.style.display = 'inline-block';
        if (nameDisplay) nameDisplay.innerText = user.companyName || user.fullName || 'Valued Customer';
        if (emailDisplay) emailDisplay.innerText = user.email;

        const companyInput = document.getElementById('pCompanyName');
        const emailInput = document.getElementById('pEmail');

        if (companyInput && (user.companyName || user.fullName)) {
            companyInput.value = user.companyName || user.fullName;
        }
        if (emailInput && user.email) {
            emailInput.value = user.email;
        }
    }

    logout() {
        Account.logout();
    }

    bindEvents() {
        const form = document.getElementById('portalOrderForm');
        if (form) {
            form.addEventListener('submit', (e) => this.handleOrderSubmit(e));
        }

        const prodSelect = document.getElementById('pProductId');
        const qtyInput = document.getElementById('pQuantity');

        if (prodSelect) {
            prodSelect.addEventListener('change', () => this.updateQuotation());
        }
        if (qtyInput) {
            qtyInput.addEventListener('input', () => this.updateQuotation());
        }
        document.getElementById('btnRefreshMyOrders')?.addEventListener('click', () => this.loadMyOrders());
        document.getElementById('btnRefreshMyInvoices')?.addEventListener('click', () => this.loadMyInvoices());

        // Invoice modal: close on backdrop click or Escape; printing hides everything else (see .print-invoice in style.css)
        const invoiceModal = document.getElementById('modalInvoice');
        invoiceModal?.addEventListener('click', (e) => {
            if (e.target === invoiceModal) this.closeInvoice();
        });
        document.addEventListener('keydown', (e) => {
            if (e.key === 'Escape') this.closeInvoice();
        });
        window.addEventListener('afterprint', () => document.body.classList.remove('print-invoice'));
    }

    async loadCatalog() {
        try {
            const res = await fetch('/api/v1/customer-portal/catalog');
            const data = await res.json();
            if (data && data.data) {
                this.products = data.data;
            } else {
                const fallbackRes = await fetch('/api/v1/products');
                const fallbackData = await fallbackRes.json();
                this.products = fallbackData.data || [];
            }
            this.renderCatalog();
            this.updateQuotation();
        } catch (err) {
            console.error('Failed to load chemical catalog:', err);
            this.showToast('Could not connect to factory backend.', 'error');
        }
    }

    renderCatalog() {
        const select = document.getElementById('pProductId');
        const container = document.getElementById('catalogListContainer');

        if (!this.products || this.products.length === 0) {
            if (select) select.innerHTML = '<option disabled>No chemical products available</option>';
            if (container) container.innerHTML = '<p class="text-muted text-center">No chemicals currently registered in plant catalog.</p>';
            return;
        }

        if (select) {
            select.innerHTML = this.products.map(p => `
                <option value="${Number(p.id)}" data-price="${this.esc(p.benchmarkSellingPrice || p.standardCost || 35.00)}" data-unit="${this.esc(p.unitOfMeasure)}">
                    ${this.esc(p.code)} — ${this.esc(p.name)} (₹${parseFloat(p.benchmarkSellingPrice || p.standardCost || 35.00).toFixed(2)} / ${this.esc(p.unitOfMeasure)})
                </option>
            `).join('');
        }

        if (container) {
            container.innerHTML = this.products.map((p, idx) => `
                <div class="catalog-card ${idx === 0 ? 'active' : ''}" onclick="portal.selectProduct(${Number(p.id)})">
                    <div>
                        <div style="font-weight: 700; color: var(--text-primary); font-size: 0.95rem;">${this.esc(p.name)}</div>
                        <div style="font-size: 0.8rem; color: var(--text-muted); font-family: 'JetBrains Mono', monospace; margin-top: 2px;">
                            ${this.esc(p.code)} • ${this.esc(p.rawMaterialsDescription || 'Certified Grade Reagent')}
                        </div>
                    </div>
                    <div style="text-align: right;">
                        <div style="font-size: 1.05rem; font-weight: 700; color: #34d399; font-family: 'JetBrains Mono', monospace;">
                            ₹${parseFloat(p.benchmarkSellingPrice || p.standardCost || 35.00).toFixed(2)}
                        </div>
                        <div style="font-size: 0.75rem; color: var(--text-muted);">per ${this.esc(p.unitOfMeasure)}</div>
                    </div>
                </div>
            `).join('');
        }
    }

    selectProduct(productId) {
        const select = document.getElementById('pProductId');
        if (select) {
            select.value = productId;
            this.updateQuotation();

            document.querySelectorAll('.catalog-card').forEach(card => card.classList.remove('active'));
            const cards = document.querySelectorAll('.catalog-card');
            const foundIdx = this.products.findIndex(p => p.id === productId);
            if (foundIdx >= 0 && cards[foundIdx]) {
                cards[foundIdx].classList.add('active');
            }
        }
    }

    updateQuotation() {
        const select = document.getElementById('pProductId');
        const qtyInput = document.getElementById('pQuantity');
        const unitLabel = document.getElementById('pUnitLabel');

        const qPriceEl = document.getElementById('qUnitPrice');
        const qQtyEl = document.getElementById('qQuantity');
        const qTotalEl = document.getElementById('qTotalAmount');

        if (!select || !select.value) return;

        const selectedOption = select.options[select.selectedIndex];
        const unitPrice = parseFloat(selectedOption?.getAttribute('data-price') || 35.00);
        const unit = selectedOption?.getAttribute('data-unit') || 'Liters';
        const qty = parseFloat(qtyInput?.value || 0);

        if (unitLabel) unitLabel.innerText = unit;
        if (qPriceEl) qPriceEl.innerText = `₹${unitPrice.toFixed(2)} / ${unit}`;
        if (qQtyEl) qQtyEl.innerText = `${qty.toLocaleString('en-IN')} ${unit}`;

        const total = (qty > 0 && !isNaN(qty)) ? qty * unitPrice : 0;
        if (qTotalEl) {
            qTotalEl.innerText = `₹${total.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
        }
    }

    async handleOrderSubmit(e) {
        e.preventDefault();

        const btn = document.getElementById('btnSubmitOrder');
        const companyName = document.getElementById('pCompanyName').value.trim();
        const gstNumber = document.getElementById('pGstNumber').value.trim().toUpperCase();
        const email = document.getElementById('pEmail').value.trim();
        const phone = document.getElementById('pPhone').value.trim();
        const address = document.getElementById('pAddress').value.trim();
        const productId = parseInt(document.getElementById('pProductId').value);
        const quantity = parseFloat(document.getElementById('pQuantity').value);
        const notes = document.getElementById('pNotes').value.trim();

        if (!companyName || !gstNumber || !email || isNaN(productId) || isNaN(quantity) || quantity <= 0) {
            this.showToast('Please fill all required fields correctly.', 'error');
            return;
        }

        const payload = {
            companyName,
            gstNumber,
            email,
            phone,
            deliveryAddress: address,
            productId,
            quantity,
            notes
        };

        if (btn) {
            btn.disabled = true;
            btn.innerText = 'Submitting Demand to Plant...';
        }

        try {
            const headers = { 'Content-Type': 'application/json' };
            const token = this.getAuthToken();
            if (token) headers['Authorization'] = `Bearer ${token}`;

            const res = await fetch('/api/v1/customer-portal/orders', {
                method: 'POST',
                headers,
                body: JSON.stringify(payload)
            });

            if (res.status === 401) {
                // Session expired or missing: the token is already invalid, so just sign out locally.
                Account.clearSession();
                window.location.href = '/login.html';
                return;
            }

            const data = await res.json();
            if (!res.ok) {
                throw new Error(data.message || 'Failed to place order.');
            }

            const order = data.data;
            this.showToast(`Order ${order.orderNumber} successfully registered!`, 'success');

            const confCard = document.getElementById('orderConfirmationCard');
            if (confCard) {
                confCard.style.display = 'block';
                document.getElementById('confOrderNumber').innerText = order.orderNumber;
                document.getElementById('confCompanyName').innerText = companyName;
                document.getElementById('confGst').innerText = gstNumber;
                document.getElementById('confStatus').innerText = this.statusLabel(order.status);
                document.getElementById('confProductQty').innerText = this.orderItemsText(order);
                document.getElementById('confExpectedDelivery').innerText = this.formatDate(order.expectedDeliveryDate);
                document.getElementById('confTotal').innerText = this.formatMoney(order.totalAmount);

                confCard.scrollIntoView({ behavior: 'smooth' });
            }

            document.getElementById('pNotes').value = '';
            document.getElementById('pQuantity').value = '500';
            this.updateQuotation();
            await this.loadMyOrders();

        } catch (err) {
            console.error('Order submission error:', err);
            this.showToast(err.message || 'Order failed. Please check details and try again.', 'error');
        } finally {
            if (btn) {
                btn.disabled = false;
                btn.innerText = 'Submit Purchase Demand to Factory';
            }
        }
    }

    // ------------------------------------------------------------------ my orders

    /** GET /customer-portal/orders: the signed-in customer's orders, newest first (empty until the first order). */
    async loadMyOrders() {
        const tbody = document.querySelector('#myOrdersTable tbody');
        if (!tbody) return;
        try {
            const res = await fetch('/api/v1/customer-portal/orders', {
                headers: { 'Authorization': `Bearer ${this.getAuthToken()}` }
            });
            if (res.status === 401) {
                Account.clearSession();
                window.location.href = '/login.html';
                return;
            }
            const json = await res.json().catch(() => ({}));
            if (!res.ok) {
                throw new Error(json.message || 'Could not load your orders.');
            }
            this.myOrders = json.data || [];
            this.renderMyOrders();
        } catch (err) {
            tbody.innerHTML = `<tr><td colspan="6" class="text-center text-muted" style="padding: 20px;">${this.esc(err.message || 'Could not load your orders.')}</td></tr>`;
        }
    }

    renderMyOrders() {
        const tbody = document.querySelector('#myOrdersTable tbody');
        if (!tbody) return;
        if (this.myOrders.length === 0) {
            tbody.innerHTML = '<tr><td colspan="6" class="text-center text-muted" style="padding: 20px;">You have not placed any orders yet.</td></tr>';
            return;
        }
        tbody.innerHTML = this.myOrders.map(o => {
            const lines = this.orderLines(o);
            const items = lines.length === 0
                ? '<span class="text-muted">—</span>'
                : lines.map(l => `
                    <div style="white-space: nowrap;">
                        <strong>${this.esc(l.productName || l.productCode)}</strong>
                        <span class="text-muted mono" style="font-size: 0.78rem;">${this.esc(l.productCode)}</span>
                        — <span class="mono">${this.formatNumber(l.orderedQuantity)} ${this.esc(l.unit || '')}</span>
                        <span class="text-muted mono" style="font-size: 0.78rem;">@ ${this.formatMoney(l.unitPrice)}</span>
                    </div>`).join('');
            const reason = o.status === 'CANCELLED' && o.cancellationReason
                ? `<small class="cancel-reason">Reason: ${this.esc(o.cancellationReason)}</small>`
                : '';
            return `
                <tr>
                    <td class="mono"><strong>${this.esc(o.orderNumber)}</strong></td>
                    <td>${this.esc(this.formatDate(o.orderDate))}</td>
                    <td>${this.statusBadge(o.status)}${reason}</td>
                    <td>${items}</td>
                    <td>${this.esc(this.formatDate(o.expectedDeliveryDate))}</td>
                    <td class="mono"><strong>${this.formatMoney(o.totalAmount)}</strong></td>
                </tr>`;
        }).join('');
    }

    /** Lines of a CustomerOrderView; single-line views may only carry the legacy product fields. */
    orderLines(order) {
        if (!order) return [];
        if (Array.isArray(order.lines) && order.lines.length > 0) return order.lines;
        if (order.productCode == null) return [];
        return [{
            lineNumber: 1, productCode: order.productCode, productName: order.productName,
            orderedQuantity: order.orderedQuantity, unit: order.unit, unitPrice: order.unitPrice, lineAmount: order.totalAmount
        }];
    }

    orderItemsText(order) {
        const lines = this.orderLines(order);
        if (lines.length === 0) return '—';
        return lines.map(l => `${l.productName || l.productCode || 'Chemical'} (${`${this.formatNumber(l.orderedQuantity)} ${l.unit || ''}`.trim()})`).join(', ');
    }

    statusLabel(status) {
        return {
            CONFIRMED: 'Confirmed — in production planning',
            DISPATCHED: 'Dispatched',
            DELIVERED: 'Delivered',
            CANCELLED: 'Cancelled'
        }[status] || status || '—';
    }

    statusBadge(status) {
        const cls = { CONFIRMED: 'badge-info', DISPATCHED: 'badge-warning', DELIVERED: 'badge-success', CANCELLED: 'badge-danger' }[status] || 'badge-info';
        return `<span class="badge ${cls}">${this.esc(this.statusLabel(status))}</span>`;
    }

    // ------------------------------------------------------------------ my invoices

    /** GET /customer-portal/invoices: the signed-in customer's GST invoices, newest first. */
    async loadMyInvoices() {
        const tbody = document.querySelector('#myInvoicesTable tbody');
        if (!tbody) return;
        try {
            const json = await this.portalGet('/api/v1/customer-portal/invoices', 'Could not load your invoices.');
            if (!json) return;
            this.myInvoices = json.data || [];
            this.renderMyInvoices();
        } catch (err) {
            tbody.innerHTML = `<tr><td colspan="9" class="text-center text-muted" style="padding: 20px;">${this.esc(err.message || 'Could not load your invoices.')}</td></tr>`;
        }
    }

    /** Authenticated GET; returns the parsed body, or null after redirecting to sign-in on 401. */
    async portalGet(url, fallbackMessage) {
        const res = await fetch(url, { headers: { 'Authorization': `Bearer ${this.getAuthToken()}` } });
        if (res.status === 401) {
            Account.clearSession();
            window.location.href = '/login.html';
            return null;
        }
        const json = await res.json().catch(() => ({}));
        if (!res.ok) {
            throw new Error(json.message || fallbackMessage);
        }
        return json;
    }

    renderMyInvoices() {
        const tbody = document.querySelector('#myInvoicesTable tbody');
        if (!tbody) return;
        if (this.myInvoices.length === 0) {
            tbody.innerHTML = '<tr><td colspan="9" class="text-center text-muted" style="padding: 20px;">No invoices yet. An invoice is issued when an order is delivered.</td></tr>';
            return;
        }
        tbody.innerHTML = this.myInvoices.map(inv => {
            const open = inv.status === 'ISSUED' || inv.status === 'PARTIALLY_PAID';
            const days = Number(inv.daysOverdue || 0);
            const due = open && days > 0
                ? `<strong style="color: #f87171;">${this.esc(this.fmtDate(inv.dueDate))}</strong><small class="cancel-reason" style="color: #f87171;">${days} day${days === 1 ? '' : 's'} overdue</small>`
                : this.esc(this.fmtDate(inv.dueDate));
            return `
                <tr>
                    <td class="mono"><strong>${this.esc(inv.invoiceNumber)}</strong></td>
                    <td>${this.esc(this.fmtDate(inv.invoiceDate))}</td>
                    <td class="mono">${this.esc(inv.salesOrderNumber || '—')}</td>
                    <td class="mono"><strong>${this.formatMoney(inv.grandTotal)}</strong></td>
                    <td class="mono">${this.formatMoney(inv.amountPaid)}</td>
                    <td class="mono"><strong${open && Number(inv.outstandingAmount || 0) > 0 ? ' class="text-warning"' : ''}>${this.formatMoney(inv.status === 'CANCELLED' ? 0 : inv.outstandingAmount)}</strong></td>
                    <td>${due}</td>
                    <td>${this.invoiceStatusBadge(inv.status)}</td>
                    <td><button type="button" class="btn btn-outline btn-sm" onclick="portal.openInvoice(${Number(inv.id)})">View</button></td>
                </tr>`;
        }).join('');
    }

    async openInvoice(invoiceId) {
        try {
            const json = await this.portalGet(`/api/v1/customer-portal/invoices/${Number(invoiceId)}`, 'Could not load the invoice.');
            if (!json || !json.data) return;
            const inv = json.data;
            document.getElementById('invoiceModalTitle').innerText = `Tax Invoice ${inv.invoiceNumber}`;
            document.getElementById('invoiceModalBody').innerHTML = this.taxInvoiceHtml(inv, { showRecordedBy: false });
            document.getElementById('modalInvoice').classList.add('active');
        } catch (err) {
            this.showToast(err.message || 'Could not load the invoice.', 'error');
        }
    }

    closeInvoice() {
        document.getElementById('modalInvoice')?.classList.remove('active');
    }

    printInvoice() {
        // The class only affects print media; the 'afterprint' listener removes it again.
        document.body.classList.add('print-invoice');
        window.print();
    }

    invoiceStatusBadge(status) {
        const style = {
            ISSUED: ['badge-info', 'Unpaid'],
            PARTIALLY_PAID: ['badge-warning', 'Partly paid'],
            PAID: ['badge-success', 'Paid'],
            CANCELLED: ['badge-danger', 'Cancelled']
        }[status] || ['badge-info', status || '—'];
        return `<span class="badge ${style[0]}">${this.esc(style[1])}</span>`;
    }

    // --- Tax invoice document: kept identical to ChemicalFactoryApp.taxInvoiceHtml in js/app.js ---
    fmtMoney(value) {
        return this.formatMoney(value);
    }

    fmtQty(value) {
        return this.formatNumber(value);
    }

    /** Plain amount with Indian digit grouping and 2 decimals (no currency sign). */
    fmtAmount(value) {
        return Number(value || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    }

    /** GST rate label: 18 -> "18%", 0.25 -> "0.25%". */
    fmtRate(value) {
        return `${Number(value || 0)}%`;
    }

    /** "2026-11-30" -> "30 Nov 2026" (plain text: escape before inserting as HTML). */
    fmtDate(value) {
        if (!value) return '—';
        const d = new Date(String(value).length === 10 ? `${value}T00:00:00` : value);
        return isNaN(d.getTime()) ? String(value) : d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
    }

    paymentMethodLabel(method) {
        return { BANK_TRANSFER: 'Bank transfer', UPI: 'UPI', CHEQUE: 'Cheque', CASH: 'Cash', CARD: 'Card' }[method] || String(method || '—');
    }

    /**
     * Printable Indian GST tax invoice. Intra-state supplies show CGST + SGST columns,
     * inter-state supplies an IGST column. Every server value is escaped.
     */
    taxInvoiceHtml(inv, { showRecordedBy = false } = {}) {
        const e = v => this.esc(v);
        const amt = v => this.fmtAmount(v);
        const intra = inv.supplyType !== 'INTER_STATE';
        const lines = Array.isArray(inv.lines) ? inv.lines : [];
        const breakup = Array.isArray(inv.taxBreakup) ? inv.taxBreakup : [];
        const payments = Array.isArray(inv.payments) ? inv.payments : [];
        const open = inv.status === 'ISSUED' || inv.status === 'PARTIALLY_PAID';
        const days = Number(inv.daysOverdue || 0);
        const halfRate = r => this.fmtRate(Number(r || 0) / 2);
        const stateText = (name, code) => (name || code) ? `${e(name || '—')}${code ? ` (Code ${e(code)})` : ''}` : '—';

        const stamp = inv.status === 'CANCELLED'
            ? '<div class="ti-stamp ti-stamp-cancelled">CANCELLED</div>'
            : inv.status === 'PAID' ? '<div class="ti-stamp ti-stamp-paid">PAID</div>' : '';

        const taxHeads = intra
            ? '<th class="ti-num">CGST (₹)</th><th class="ti-num">SGST (₹)</th>'
            : '<th class="ti-num">IGST (₹)</th>';
        const lineRows = lines.length === 0
            ? `<tr><td colspan="${intra ? 10 : 9}" class="ti-center">No lines.</td></tr>`
            : lines.map(l => `
                <tr>
                    <td class="ti-center">${e(l.lineNumber)}</td>
                    <td><strong>${e(l.description || l.productCode)}</strong>${l.productCode ? `<div class="ti-muted">${e(l.productCode)}</div>` : ''}</td>
                    <td class="ti-center ti-mono">${e(l.hsnCode || '—')}</td>
                    <td class="ti-num">${e(this.fmtQty(l.quantity))} ${e(l.unit || '')}</td>
                    <td class="ti-num">${amt(l.unitPrice)}</td>
                    <td class="ti-num">${amt(l.taxableValue)}</td>
                    <td class="ti-center">${e(this.fmtRate(l.gstRate))}</td>
                    ${intra
                        ? `<td class="ti-num">${amt(l.cgstAmount)}<div class="ti-muted">@ ${e(halfRate(l.gstRate))}</div></td>
                           <td class="ti-num">${amt(l.sgstAmount)}<div class="ti-muted">@ ${e(halfRate(l.gstRate))}</div></td>`
                        : `<td class="ti-num">${amt(l.igstAmount)}</td>`}
                    <td class="ti-num"><strong>${amt(l.lineTotal)}</strong></td>
                </tr>`).join('');
        const lineFoot = `
            <tr>
                <td colspan="5" class="ti-num">Total</td>
                <td class="ti-num">${amt(inv.taxableAmount)}</td>
                <td></td>
                ${intra ? `<td class="ti-num">${amt(inv.cgstAmount)}</td><td class="ti-num">${amt(inv.sgstAmount)}</td>` : `<td class="ti-num">${amt(inv.igstAmount)}</td>`}
                <td class="ti-num">${amt(Number(inv.taxableAmount || 0) + Number(inv.totalTax || 0))}</td>
            </tr>`;

        const breakupRows = breakup.map(b => {
            const tax = Number(b.cgstAmount || 0) + Number(b.sgstAmount || 0) + Number(b.igstAmount || 0);
            return `
                <tr>
                    <td>${e(this.fmtRate(b.gstRate))}</td>
                    <td class="ti-num">${amt(b.taxableValue)}</td>
                    ${intra ? `<td class="ti-num">${amt(b.cgstAmount)}</td><td class="ti-num">${amt(b.sgstAmount)}</td>` : `<td class="ti-num">${amt(b.igstAmount)}</td>`}
                    <td class="ti-num">${amt(tax)}</td>
                </tr>`;
        }).join('');
        const breakupTable = `
            <table class="ti-table">
                <thead><tr><th>GST Rate</th><th class="ti-num">Taxable Value</th>${intra ? '<th class="ti-num">CGST</th><th class="ti-num">SGST</th>' : '<th class="ti-num">IGST</th>'}<th class="ti-num">Total Tax</th></tr></thead>
                <tbody>${breakupRows || `<tr><td colspan="${intra ? 5 : 4}" class="ti-center">—</td></tr>`}</tbody>
                <tfoot><tr>
                    <td>Total</td>
                    <td class="ti-num">${amt(inv.taxableAmount)}</td>
                    ${intra ? `<td class="ti-num">${amt(inv.cgstAmount)}</td><td class="ti-num">${amt(inv.sgstAmount)}</td>` : `<td class="ti-num">${amt(inv.igstAmount)}</td>`}
                    <td class="ti-num">${amt(inv.totalTax)}</td>
                </tr></tfoot>
            </table>`;

        const roundOff = Number(inv.roundOff || 0);
        const totals = `
            <table class="ti-totals">
                <tr><td>Taxable Amount</td><td class="ti-num">${amt(inv.taxableAmount)}</td></tr>
                ${intra
                    ? `<tr><td>CGST</td><td class="ti-num">${amt(inv.cgstAmount)}</td></tr>
                       <tr><td>SGST</td><td class="ti-num">${amt(inv.sgstAmount)}</td></tr>`
                    : `<tr><td>IGST</td><td class="ti-num">${amt(inv.igstAmount)}</td></tr>`}
                <tr><td>Round Off</td><td class="ti-num">${roundOff > 0 ? '+' : ''}${amt(roundOff)}</td></tr>
                <tr class="ti-grand"><td>Grand Total</td><td class="ti-num">₹${amt(inv.grandTotal)}</td></tr>
                <tr><td>Amount Paid</td><td class="ti-num">${amt(inv.amountPaid)}</td></tr>
                <tr><td><strong>Balance Due</strong></td><td class="ti-num"><strong>₹${amt(inv.status === 'CANCELLED' ? 0 : inv.outstandingAmount)}</strong></td></tr>
            </table>`;

        const paymentRows = payments.map(p => `
            <tr>
                <td>${e(this.fmtDate(p.paymentDate))}</td>
                <td>${e(this.paymentMethodLabel(p.method))}</td>
                <td class="ti-mono">${e(p.reference || '—')}</td>
                <td>${e(p.notes || '')}</td>
                ${showRecordedBy ? `<td class="ti-mono">${e(p.recordedBy || '—')}</td>` : ''}
                <td class="ti-num">${amt(p.amount)}</td>
            </tr>`).join('');
        const paymentsSection = payments.length === 0 ? '' : `
            <div class="ti-section">
                <div class="ti-label">Payments Received</div>
                <table class="ti-table">
                    <thead><tr><th>Date</th><th>Method</th><th>Reference</th><th>Notes</th>${showRecordedBy ? '<th>Recorded By</th>' : ''}<th class="ti-num">Amount (₹)</th></tr></thead>
                    <tbody>${paymentRows}</tbody>
                    <tfoot><tr><td colspan="${showRecordedBy ? 5 : 4}" class="ti-num">Total Paid</td><td class="ti-num">${amt(inv.amountPaid)}</td></tr></tfoot>
                </table>
            </div>`;

        return `
            <div class="tax-invoice">
                ${stamp}
                <div class="ti-heading">
                    <div class="ti-title">TAX INVOICE</div>
                    <div class="ti-subtitle">Original for Recipient</div>
                </div>
                <div class="ti-grid">
                    <div class="ti-cell">
                        <div class="ti-label">Seller</div>
                        <div class="ti-party">${e(inv.sellerName || '—')}</div>
                        ${inv.sellerAddress ? `<div class="ti-address">${e(inv.sellerAddress)}</div>` : ''}
                        <div><span class="ti-key">GSTIN:</span> <span class="ti-mono">${e(inv.sellerGstin || '—')}</span></div>
                        <div><span class="ti-key">State:</span> ${stateText(inv.sellerStateName, inv.sellerStateCode)}</div>
                    </div>
                    <div class="ti-cell">
                        <table class="ti-meta">
                            <tr><td>Invoice No.</td><td class="ti-mono"><strong>${e(inv.invoiceNumber)}</strong></td></tr>
                            <tr><td>Invoice Date</td><td>${e(this.fmtDate(inv.invoiceDate))}</td></tr>
                            <tr><td>Due Date</td><td>${e(this.fmtDate(inv.dueDate))}${open && days > 0 ? ` <span class="ti-overdue">(${days} day${days === 1 ? '' : 's'} overdue)</span>` : ''}</td></tr>
                            <tr><td>Sales Order No.</td><td class="ti-mono">${e(inv.salesOrderNumber || '—')}</td></tr>
                            <tr><td>Supply Type</td><td>${intra ? 'Intra-state (CGST + SGST)' : 'Inter-state (IGST)'}</td></tr>
                        </table>
                    </div>
                    <div class="ti-cell">
                        <div class="ti-label">Buyer (Bill to / Ship to)</div>
                        <div class="ti-party">${e(inv.buyerName || '—')}</div>
                        ${inv.buyerAddress ? `<div class="ti-address">${e(inv.buyerAddress)}</div>` : ''}
                        <div><span class="ti-key">GSTIN:</span> ${inv.buyerGstin ? `<span class="ti-mono">${e(inv.buyerGstin)}</span>` : 'Unregistered'}</div>
                        ${inv.customerCode ? `<div><span class="ti-key">Customer Code:</span> <span class="ti-mono">${e(inv.customerCode)}</span></div>` : ''}
                    </div>
                    <div class="ti-cell">
                        <table class="ti-meta">
                            <tr><td>Place of Supply</td><td><strong>${stateText(inv.placeOfSupplyName, inv.placeOfSupply)}</strong></td></tr>
                            <tr><td>Reverse Charge</td><td>No</td></tr>
                            <tr><td>Currency</td><td>${e(inv.currency || 'INR')}</td></tr>
                        </table>
                    </div>
                </div>
                <div class="ti-table-wrap">
                    <table class="ti-table">
                        <thead>
                            <tr>
                                <th class="ti-center">#</th>
                                <th>Description of Goods</th>
                                <th class="ti-center">HSN</th>
                                <th class="ti-num">Qty</th>
                                <th class="ti-num">Rate (₹)</th>
                                <th class="ti-num">Taxable Value (₹)</th>
                                <th class="ti-center">GST %</th>
                                ${taxHeads}
                                <th class="ti-num">Amount (₹)</th>
                            </tr>
                        </thead>
                        <tbody>${lineRows}</tbody>
                        <tfoot>${lineFoot}</tfoot>
                    </table>
                </div>
                <div class="ti-bottom">
                    <div>
                        <div class="ti-label">Amount Chargeable (in words)</div>
                        <div class="ti-words">${e(inv.amountInWords || '—')}</div>
                        <div class="ti-label" style="margin-top: 12px;">Tax Summary by Rate</div>
                        ${breakupTable}
                    </div>
                    <div>${totals}</div>
                </div>
                ${inv.status === 'CANCELLED' ? `<div class="ti-note"><strong>Cancelled.</strong> ${e(inv.cancellationReason ? `Reason: ${inv.cancellationReason}` : '')}</div>` : ''}
                ${paymentsSection}
                <div class="ti-sign">
                    <div class="ti-muted">This is a computer-generated invoice.</div>
                    <div class="ti-signatory">
                        For ${e(inv.sellerName || '')}
                        <div class="ti-sig-line"></div>
                        Authorised Signatory
                    </div>
                </div>
            </div>`;
    }

    // ------------------------------------------------------------------ formatting

    /** Escapes a server- or user-provided value for safe use inside innerHTML. */
    esc(value) {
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
        const d = new Date(String(value).length === 10 ? value + 'T00:00:00' : value);
        return isNaN(d) ? String(value) : d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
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

const portal = new CustomerPortalApp();
