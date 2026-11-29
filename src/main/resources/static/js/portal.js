/**
 * Chemical-Factory — Customer Procurement Portal Frontend Controller
 */
class CustomerPortalApp {
    constructor() {
        this.products = [];
        this.init();
    }

    async init() {
        if (!this.checkAuth()) {
            return;
        }
        this.bindEvents();
        await this.loadCatalog();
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
                <option value="${p.id}" data-price="${p.benchmarkSellingPrice || p.standardCost || 35.00}" data-unit="${p.unitOfMeasure}">
                    ${p.code} — ${p.name} (₹${parseFloat(p.benchmarkSellingPrice || p.standardCost || 35.00).toFixed(2)} / ${p.unitOfMeasure})
                </option>
            `).join('');
        }

        if (container) {
            container.innerHTML = this.products.map((p, idx) => `
                <div class="catalog-card ${idx === 0 ? 'active' : ''}" onclick="portal.selectProduct(${p.id})">
                    <div>
                        <div style="font-weight: 700; color: var(--text-primary); font-size: 0.95rem;">${p.name}</div>
                        <div style="font-size: 0.8rem; color: var(--text-muted); font-family: 'JetBrains Mono', monospace; margin-top: 2px;">
                            ${p.code} • ${p.rawMaterialsDescription || 'Certified Grade Reagent'}
                        </div>
                    </div>
                    <div style="text-align: right;">
                        <div style="font-size: 1.05rem; font-weight: 700; color: #34d399; font-family: 'JetBrains Mono', monospace;">
                            ₹${parseFloat(p.benchmarkSellingPrice || p.standardCost || 35.00).toFixed(2)}
                        </div>
                        <div style="font-size: 0.75rem; color: var(--text-muted);">per ${p.unitOfMeasure}</div>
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
                document.getElementById('confProductQty').innerText = `${order.productName || 'Chemical'} (${parseFloat(order.orderedQuantity).toLocaleString('en-IN')} ${order.unit || ''})`;
                document.getElementById('confTotal').innerText = `₹${parseFloat(order.totalAmount || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

                confCard.scrollIntoView({ behavior: 'smooth' });
            }

            document.getElementById('pNotes').value = '';
            document.getElementById('pQuantity').value = '500';
            this.updateQuotation();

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
