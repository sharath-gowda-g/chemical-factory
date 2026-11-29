/**
 * Chemical Factory — Enterprise Operations Console
 * Vanilla JS Application communicating with Spring Boot REST APIs
 */

const API_BASE = '/api/v1';

class ChemicalFactoryApp {
    constructor() {
        window.app = this;
        this.products = [];
        this.customers = [];
        this.suppliers = [];
        this.salesOrders = [];
        this.purchaseOrders = [];
        this.materialLots = [];
        this.qcInspections = [];
        this.materialRequirements = [];
        this.costingAnalyses = [];
        this.currentLotFilter = 'ALL';
        
        // Search filters
        this.searchTerm = {
            products: '',
            sales: '',
            po: '',
            lots: '',
            qc: ''
        };

        // Auto Refresh
        this.autoRefreshInterval = null;

        this.init();
    }

    async init() {
        if (!this.checkAuth()) {
            return;
        }
        this.bindEvents();
        this.updateUserHeader();
        await this.loadAllData();
        this.setupAutoRefresh();
        this.updateConnectionStatus(true);
    }

    checkAuth() {
        const token = this.getAuthToken();
        const user = this.getCurrentUser();
        if (!token || !user) {
            window.location.href = '/login.html';
            return false;
        }
        if (user.role === 'ROLE_CUSTOMER') {
            window.location.href = '/customer-portal.html';
            return false;
        }
        if (user.role === 'ROLE_SUPPLIER') {
            window.location.href = '/supplier-portal.html';
            return false;
        }
        return true;
    }

    // --- Event Bindings ---
    bindEvents() {
        // Tab Navigation
        document.querySelectorAll('.nav-item').forEach(btn => {
            btn.addEventListener('click', () => {
                const tab = btn.dataset.tab;
                this.switchTab(tab);
            });
        });

        // Pipeline Jump Links
        document.querySelectorAll('.step-card').forEach(card => {
            card.addEventListener('click', () => {
                const targetTab = card.dataset.jump;
                if (targetTab) this.switchTab(targetTab);
            });
        });

        // Sync Data Button
        document.getElementById('btnRefreshAll')?.addEventListener('click', () => {
            this.loadAllData();
            this.showToast('Data refreshed successfully', 'info');
        });

        // Auto Refresh Toggle
        document.getElementById('chkAutoRefresh')?.addEventListener('change', (e) => {
            if (e.target.checked) {
                this.setupAutoRefresh();
                this.showToast('Live Sync enabled (10s)', 'info');
            } else {
                this.clearAutoRefresh();
                this.showToast('Live Sync paused', 'info');
            }
        });

        // Clear Logs
        document.getElementById('btnClearLogs')?.addEventListener('click', () => {
            const logs = document.getElementById('activityLogs');
            if (logs) logs.innerHTML = '<div class="log-entry log-info"><span class="log-time">Now</span><span class="log-msg">Logs cleared.</span></div>';
        });

        // Reset Factory Data: the button's inline onclick opens the confirmation modal
        // (binding a second listener here opened it twice).

        // Inventory Lot Filter Buttons
        document.querySelectorAll('.lot-filter').forEach(btn => {
            btn.addEventListener('click', () => {
                document.querySelectorAll('.lot-filter').forEach(b => b.classList.remove('active'));
                btn.classList.add('active');
                this.currentLotFilter = btn.dataset.filter;
                this.renderInventory();
            });
        });

        // Search Inputs
        document.getElementById('searchProducts')?.addEventListener('input', (e) => {
            this.searchTerm.products = e.target.value.toLowerCase().trim();
            this.renderProducts();
        });
        document.getElementById('searchSales')?.addEventListener('input', (e) => {
            this.searchTerm.sales = e.target.value.toLowerCase().trim();
            this.renderSalesOrders();
        });
        document.getElementById('searchPo')?.addEventListener('input', (e) => {
            this.searchTerm.po = e.target.value.toLowerCase().trim();
            this.renderProcurement();
        });
        document.getElementById('searchLots')?.addEventListener('input', (e) => {
            this.searchTerm.lots = e.target.value.toLowerCase().trim();
            this.renderInventory();
        });
        document.getElementById('searchQc')?.addEventListener('input', (e) => {
            this.searchTerm.qc = e.target.value.toLowerCase().trim();
            this.renderQuality();
        });

        // Modal Openers
        document.getElementById('btnOpenProductModal')?.addEventListener('click', () => this.openModal('modalProduct'));
        document.getElementById('btnOpenCustomerModal')?.addEventListener('click', () => this.openModal('modalCustomer'));
        document.getElementById('btnOpenSupplierModal')?.addEventListener('click', () => this.openModal('modalSupplier'));
        document.getElementById('btnOpenSalesModal')?.addEventListener('click', () => this.openSalesModal());
        document.getElementById('btnOpenPoModal')?.addEventListener('click', () => this.openPoModal());
        document.getElementById('btnOpenQcModal')?.addEventListener('click', () => this.openQcModal());

        // Form Submissions
        document.getElementById('formProduct')?.addEventListener('submit', (e) => this.handleProductSubmit(e));
        document.getElementById('formCustomer')?.addEventListener('submit', (e) => this.handleCustomerSubmit(e));
        document.getElementById('formSupplier')?.addEventListener('submit', (e) => this.handleSupplierSubmit(e));
        document.getElementById('formSupplierLogin')?.addEventListener('submit', (e) => this.handleSupplierLoginSubmit(e));
        document.getElementById('formSalesOrder')?.addEventListener('submit', (e) => this.handleSalesOrderSubmit(e));
        document.getElementById('formPurchaseOrder')?.addEventListener('submit', (e) => this.handlePoSubmit(e));
        document.getElementById('formQcInspection')?.addEventListener('submit', (e) => this.handleQcSubmit(e));

        // Smart QC Purity validation
        document.getElementById('qcPurity')?.addEventListener('input', (e) => {
            const val = parseFloat(e.target.value || 0);
            const verdictSelect = document.getElementById('qcVerdict');
            if (verdictSelect) {
                verdictSelect.value = val >= 95.0 ? 'PASSED' : 'FAILED';
            }
        });

        // Dynamic Sales Order deal financial calculation
        const prodSelect = document.getElementById('soProductId');
        const qtyInput = document.getElementById('soQuantity');
        const priceInput = document.getElementById('soUnitPrice');
        const updateSalesFinancials = () => {
            const q = parseFloat(qtyInput?.value || 0);
            const p = parseFloat(priceInput?.value || 0);
            const prodId = parseInt(prodSelect?.value);
            const product = this.products.find(prod => prod.id === prodId);
            
            const rawMatCost = product ? parseFloat(product.rawMaterialCost || 0) : 0;
            const prodCost = product ? parseFloat(product.productionCost || 0) : 0;
            const stdCost = product ? parseFloat(product.standardCost || (rawMatCost + prodCost)) : (rawMatCost + prodCost);
            
            const revenue = q * p;
            const matCostTotal = q * (rawMatCost > 0 ? rawMatCost : stdCost);
            const prodCostTotal = q * prodCost;
            const totalCogs = matCostTotal + prodCostTotal;
            const profit = revenue - totalCogs;
            const margin = revenue > 0 ? ((profit / revenue) * 100).toFixed(1) : 0;

            const revEl = document.getElementById('soCalculatedRevenue');
            if (revEl) revEl.innerText = `₹${revenue.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

            const matEl = document.getElementById('soCalculatedMatCost');
            if (matEl) matEl.innerText = `₹${matCostTotal.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (₹${(rawMatCost > 0 ? rawMatCost : stdCost).toFixed(2)}/unit raw material)`;

            const prodEl = document.getElementById('soCalculatedProdCost');
            if (prodEl) prodEl.innerText = `₹${prodCostTotal.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (₹${prodCost.toFixed(2)}/unit reactor processing)`;

            const costEl = document.getElementById('soCalculatedCost');
            if (costEl) costEl.innerText = `₹${totalCogs.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (₹${(totalCogs / (q || 1)).toFixed(2)}/unit total COGS)`;

            const profitEl = document.getElementById('soCalculatedProfit');
            if (profitEl) {
                if (profit > 0) {
                    profitEl.style.color = '#34d399';
                    profitEl.innerText = `+₹${profit.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (+${margin}% margin)`;
                } else if (profit < 0) {
                    profitEl.style.color = '#f87171';
                    profitEl.innerText = `-₹${Math.abs(profit).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (${margin}% loss)`;
                } else {
                    profitEl.style.color = '#94a3b8';
                    profitEl.innerText = `₹0.00 (0.0% break-even)`;
                }
            }
        };
        prodSelect?.addEventListener('change', () => {
            const prodId = parseInt(prodSelect?.value);
            const product = this.products.find(prod => prod.id === prodId);
            if (product && product.benchmarkSellingPrice && priceInput) {
                priceInput.value = parseFloat(product.benchmarkSellingPrice).toFixed(2);
            }
            updateSalesFinancials();
        });
        qtyInput?.addEventListener('input', updateSalesFinancials);
        priceInput?.addEventListener('input', updateSalesFinancials);
        this.updateSalesFinancials = updateSalesFinancials;

        // Click outside modals to close
        document.querySelectorAll('.modal-overlay').forEach(overlay => {
            overlay.addEventListener('click', (e) => {
                if (e.target === overlay) {
                    this.closeModal(overlay.id);
                }
            });
        });

        // Escape key to close active modal
        document.addEventListener('keydown', (e) => {
            if (e.key === 'Escape') {
                document.querySelectorAll('.modal-overlay.active').forEach(modal => {
                    this.closeModal(modal.id);
                });
            }
        });
    }

    // --- Timestamp Formatting Helper ---
    formatDateTime(isoString) {
        if (!isoString) return '<span class="text-muted">—</span>';
        try {
            const date = new Date(isoString);
            if (isNaN(date.getTime())) return `<span class="mono">${isoString}</span>`;
            
            // Format: "Aug 27, 2026 12:20:15 PM"
            const options = {
                month: 'short',
                day: 'numeric',
                year: 'numeric',
                hour: '2-digit',
                minute: '2-digit',
                second: '2-digit',
                hour12: true
            };
            return `<span class="mono timestamp-badge">${date.toLocaleString('en-US', options)}</span>`;
        } catch (e) {
            return `<span class="mono">${isoString}</span>`;
        }
    }

    setupAutoRefresh() {
        this.clearAutoRefresh();
        this.autoRefreshInterval = setInterval(() => {
            const activeModal = document.querySelector('.modal-overlay.active');
            if (!activeModal) {
                this.loadAllData(true);
            }
        }, 10000);
    }

    clearAutoRefresh() {
        if (this.autoRefreshInterval) {
            clearInterval(this.autoRefreshInterval);
            this.autoRefreshInterval = null;
        }
    }

    switchTab(tabId) {
        document.querySelectorAll('.nav-item').forEach(btn => {
            btn.classList.toggle('active', btn.dataset.tab === tabId);
        });

        document.querySelectorAll('.tab-pane').forEach(pane => {
            pane.classList.toggle('active', pane.id === `tab-${tabId}`);
        });

        const titles = {
            dashboard: ['Operations Dashboard', 'Monitor chemical manufacturing flow, shortage alerts, and quality compliance'],
            products: ['Chemical Products & Raw Materials', 'Manage chemical SKU catalog, safety thresholds, and active formulas'],
            partners: ['Customer & Supplier Registry', 'Accounts placing chemical demand and certified raw material vendors'],
            sales: ['Customer Sales Orders (Demand Intake)', 'Track sales contracts triggering MRP calculations and production'],
            procurement: ['Material Requirement Planning (MRP) & Purchase Orders', 'Auto-calculate shortages and issue approved supplier replenishment POs'],
            inventory: ['Factory Inventory & Quarantine Bay', 'Segregation zone for incoming raw chemicals and released active stock'],
            quality: ['Quality Control (QC) & COA Lab', 'Perform analytical assay tests, verify purity/pH, and issue release certificates'],
            costing: ['Profit & Loss Ledger (P&L)', 'Sales order profitability, gross margins, and multi-lot FIFO cost audits']
        };

        if (titles[tabId]) {
            document.getElementById('pageTitle').innerText = titles[tabId][0];
            document.getElementById('pageDescription').innerText = titles[tabId][1];
        }

        if (tabId === 'costing') {
            this.renderCostingOrders();
        }
    }

    // --- Authentication Helpers ---
    getAuthToken() {
        return localStorage.getItem('chemical_factory_jwt_token');
    }

    getCurrentUser() {
        try {
            return JSON.parse(localStorage.getItem('chemical_factory_jwt_user') || 'null');
        } catch (e) { return null; }
    }

    setAuth(data) {
        if (data && data.accessToken) {
            localStorage.setItem('chemical_factory_jwt_token', data.accessToken);
            localStorage.setItem('chemical_factory_jwt_user', JSON.stringify(data));
            this.updateUserHeader();
        }
    }

    logout() {
        localStorage.removeItem('chemical_factory_jwt_token');
        localStorage.removeItem('chemical_factory_jwt_user');
        window.location.href = '/login.html';
    }

    updateUserHeader() {
        const user = this.getCurrentUser();
        const headerEl = document.getElementById('userProfileHeader');
        const emailEl = document.getElementById('headerUserEmail');
        const roleEl = document.getElementById('headerUserRole');

        if (headerEl && user) {
            headerEl.style.display = 'inline-flex';
            if (emailEl) emailEl.innerText = user.email || 'User';
            if (roleEl) {
                roleEl.innerText = user.role || 'ROLE_MANUFACTURER';
                roleEl.className = user.role === 'ROLE_CUSTOMER' ? 'badge badge-warning' : 'badge badge-info';
            }
        }

        // Admin-only controls (e.g. factory data reset). The server enforces this too;
        // hiding them just avoids offering actions that would be rejected with 403.
        const isAdmin = user && user.role === 'ROLE_ADMIN';
        document.querySelectorAll('.admin-only').forEach(el => {
            el.style.display = isAdmin ? '' : 'none';
        });
    }

    // --- API Fetch Helper ---
    async api(endpoint, options = {}) {
        try {
            const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) };
            const token = this.getAuthToken();
            if (token) {
                headers['Authorization'] = `Bearer ${token}`;
            }

            const res = await fetch(`${API_BASE}${endpoint}`, {
                headers,
                ...options
            });

            if (res.status === 401) {
                // Missing, invalid or expired token: the session is over.
                this.logout();
                throw new Error('Authentication required. Please sign in.');
            }
            if (res.status === 403) {
                // Signed in, but this role may not perform the action: keep the session.
                throw new Error('You do not have permission to perform this action.');
            }

            const json = await res.json();
            if (!res.ok) {
                const msg = json.message || json.errors?.join(', ') || 'API request failed';
                throw new Error(msg);
            }
            return json.data;
        } catch (err) {
            this.showToast(err.message, 'error');
            this.logActivity(`Error on ${endpoint}: ${err.message}`, 'danger');
            throw err;
        }
    }

    // --- Load All Data ---
    async loadAllData(silent = false) {
        try {
            const [products, customers, suppliers, salesOrders, purchaseOrders, lots, qc, mrp, costing] = await Promise.allSettled([
                this.api('/products'),
                this.api('/customers'),
                this.api('/suppliers'),
                this.api('/sales-orders'),
                this.api('/purchase-orders'),
                this.api('/inventory/lots'),
                this.api('/qc-inspections'),
                this.api('/material-requirements'),
                this.api('/costing/sales-orders')
            ]);

            if (products.status === 'fulfilled') this.products = products.value || [];
            if (customers.status === 'fulfilled') this.customers = customers.value || [];
            if (suppliers.status === 'fulfilled') this.suppliers = suppliers.value || [];
            if (salesOrders.status === 'fulfilled') this.salesOrders = salesOrders.value || [];
            if (purchaseOrders.status === 'fulfilled') this.purchaseOrders = purchaseOrders.value || [];
            if (lots.status === 'fulfilled') this.materialLots = lots.value || [];
            if (qc.status === 'fulfilled') this.qcInspections = qc.value || [];
            if (mrp.status === 'fulfilled') this.materialRequirements = mrp.value || [];
            if (costing.status === 'fulfilled') this.costingAnalyses = costing.value || [];

            this.renderAll();
            this.updateConnectionStatus(true);
        } catch (err) {
            console.error('Error loading factory data:', err);
            this.updateConnectionStatus(false);
        }
    }

    // --- Render Functions ---
    renderAll() {
        this.renderKPIs();
        this.renderDashboardAvailableStock();
        this.renderProducts();
        this.renderPartners();
        this.renderSalesOrders();
        this.renderProcurement();
        this.renderInventory();
        this.renderQuality();
        this.renderCostingOrders();
    }

    renderKPIs() {
        const prodEl = document.getElementById('kpiTotalProducts') || document.getElementById('kpiProducts');
        if (prodEl) prodEl.innerText = this.products.length;

        const partEl = document.getElementById('kpiPartners');
        if (partEl) partEl.innerText = `${this.customers.length} / ${this.suppliers.length}`;

        const soEl = document.getElementById('kpiConfirmedOrders') || document.getElementById('kpiSalesOrders');
        if (soEl) soEl.innerText = this.salesOrders.length;

        const poEl = document.getElementById('kpiOpenPo') || document.getElementById('kpiPurchaseOrders');
        if (poEl) poEl.innerText = this.purchaseOrders.filter(p => p.status !== 'RECEIVED' && p.status !== 'CANCELLED').length;

        const mrpEl = document.getElementById('kpiMrpShortages');
        if (mrpEl) {
            const openShortages = this.materialRequirements.filter(m => {
                const shortage = parseFloat(m.shortageQuantity || 0);
                if (shortage <= 0) return false;
                
                // Do not count closed or cancelled orders
                const order = this.salesOrders.find(so => so.id === m.salesOrderId || so.orderNumber === m.salesOrderNumber);
                if (order && (order.status === 'DELIVERED' || order.status === 'CANCELLED')) return false;

                const hasInFlightPo = this.purchaseOrders.some(po => 
                    po.productCode === m.productCode && (po.status === 'APPROVED' || po.status === 'PENDING' || po.status === 'CREATED')
                );
                const product = this.products.find(p => p.code === m.productCode);
                const hasStock = product && (parseFloat(product.availableStock || 0) >= parseFloat(m.requiredQuantity || 0) || parseFloat(product.quarantineStock || 0) > 0);
                return !hasInFlightPo && !hasStock;
            });
            mrpEl.innerText = openShortages.length;
            mrpEl.style.color = openShortages.length > 0 ? '#f87171' : '#34d399';
        }

        const quarantined = this.materialLots.filter(l => l.status === 'QUARANTINE').length;
        const released = this.materialLots.filter(l => l.status === 'RELEASED').length;

        const qLotEl = document.getElementById('kpiQuarantinedLots');
        if (qLotEl) qLotEl.innerText = quarantined;

        const rLotEl = document.getElementById('kpiReleasedLots');
        if (rLotEl) rLotEl.innerText = released;

        const coaEl = document.getElementById('kpiCoaCount');
        if (coaEl) coaEl.innerText = this.qcInspections.filter(q => q.status === 'PASSED').length;

        let totalProfit = 0;
        let totalRev = 0;
        this.salesOrders.forEach(so => {
            // Profit and loss is strictly updated & realized AFTER dispatching the product
            if (so.status === 'DELIVERED') {
                totalProfit += parseFloat(so.grossProfit || 0);
                totalRev += parseFloat(so.totalAmount || 0);
            }
        });
        const profitEl = document.getElementById('kpiGrossProfit');
        if (profitEl) {
            const margin = totalRev > 0 ? ((totalProfit / totalRev) * 100).toFixed(1) : 0;
            if (totalProfit > 0) {
                profitEl.style.color = '#34d399';
                profitEl.innerText = `+₹${totalProfit.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (+${margin}%)`;
            } else if (totalProfit < 0) {
                profitEl.style.color = '#f87171';
                profitEl.innerText = `-₹${Math.abs(totalProfit).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (${margin}%)`;
            } else {
                profitEl.style.color = '#94a3b8';
                profitEl.innerText = '₹0.00 (0.0%)';
            }
        }
    }

    renderDashboardAvailableStock() {
        const tbody = document.querySelector('#dashboardAvailableStockTable tbody');
        if (!tbody) return;

        // Filter products that have physical available stock (> 0)
        const availableProducts = this.products.filter(p => parseFloat(p.availableStock || 0) > 0);

        if (availableProducts.length === 0) {
            tbody.innerHTML = '<tr><td colspan="8" class="text-center text-muted" style="padding: 24px;">No active available stock in warehouse. Receive shipments or synthesize chemicals to replenish inventory.</td></tr>';
            return;
        }

        tbody.innerHTML = availableProducts.map(p => {
            const avail = parseFloat(p.availableStock || 0);
            const stdCost = parseFloat(p.standardCost || (parseFloat(p.rawMaterialCost || 0) + parseFloat(p.productionCost || 0)));
            const benchmarkPrice = parseFloat(p.benchmarkSellingPrice || 0);
            const inventoryValue = avail * stdCost;

            return `
                <tr>
                    <td class="mono"><strong>${p.code}</strong></td>
                    <td><strong>${p.name}</strong></td>
                    <td><strong class="text-success" style="font-size: 0.95rem;">${avail.toLocaleString('en-IN')} ${p.unitOfMeasure}</strong></td>
                    <td>₹${stdCost.toFixed(2)}</td>
                    <td>₹${benchmarkPrice.toFixed(2)}</td>
                    <td><strong class="text-warning">₹${inventoryValue.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</strong></td>
                    <td><span class="badge badge-success">RELEASED / READY</span></td>
                    <td>
                        <button class="btn btn-primary btn-sm" onclick="app.openSalesModalWithProduct(${p.id})">
                            Create Deal
                        </button>
                    </td>
                </tr>
            `;
        }).join('');
    }

    renderProducts() {
        const tbody = document.querySelector('#productsTable tbody');
        if (!tbody) return;

        let filtered = this.products;
        if (this.searchTerm.products) {
            filtered = filtered.filter(p => 
                p.code.toLowerCase().includes(this.searchTerm.products) || 
                p.name.toLowerCase().includes(this.searchTerm.products)
            );
        }

        if (filtered.length === 0) {
            tbody.innerHTML = `<tr><td colspan="11" class="text-center text-muted">No matching chemicals found. <button class="btn btn-outline btn-sm ml-2" onclick="app.openModal('modalProduct')">+ Register Chemical</button></td></tr>`;
            return;
        }

        tbody.innerHTML = filtered.map(p => {
            const avail = parseFloat(p.availableStock || 0);
            const quar = parseFloat(p.quarantineStock || 0);
            const rawMat = parseFloat(p.rawMaterialCost || 0);
            const prodCost = parseFloat(p.productionCost || 0);
            const stdCost = parseFloat(p.standardCost || (rawMat + prodCost));
            const benchmarkPrice = parseFloat(p.benchmarkSellingPrice || 0);
            const stdProfit = benchmarkPrice - stdCost;
            const stdMargin = benchmarkPrice > 0 ? ((stdProfit / benchmarkPrice) * 100).toFixed(1) : 0;

            return `
                <tr>
                    <td class="mono"><strong>${p.code}</strong></td>
                    <td><strong>${p.name}</strong></td>
                    <td><span class="badge badge-info">${p.unitOfMeasure}</span></td>
                    <td>₹${rawMat.toFixed(2)}</td>
                    <td>₹${prodCost.toFixed(2)}</td>
                    <td><strong class="text-warning">₹${stdCost.toFixed(2)}</strong></td>
                    <td><strong>₹${benchmarkPrice.toFixed(2)}</strong></td>
                    <td>
                        <span class="${stdProfit >= 0 ? 'badge-profit' : 'badge-loss'}">
                            ${stdProfit >= 0 ? '+' : '-'}₹${Math.abs(stdProfit).toFixed(2)} (${stdMargin}%)
                        </span>
                    </td>
                    <td><span class="text-muted" style="font-size: 0.85rem;">${p.rawMaterialsDescription || '—'}</span></td>
                    <td>
                        <strong style="color: ${avail > 0 ? '#34d399' : '#f87171'}">${avail.toLocaleString('en-IN')} ${p.unitOfMeasure}</strong>
                        ${quar > 0 ? `<br><small style="color: #fbbf24;">(${quar.toLocaleString('en-IN')} in QC)</small>` : ''}
                    </td>
                    <td>
                        <button class="btn btn-primary btn-sm" onclick="app.openSalesModalWithProduct(${p.id})">
                            Create Deal
                        </button>
                    </td>
                </tr>
            `;
        }).join('');
    }

    renderPartners() {
        // Customers
        const custTbody = document.querySelector('#customersTable tbody');
        if (custTbody) {
            if (this.customers.length === 0) {
                custTbody.innerHTML = '<tr><td colspan="5" class="text-center text-muted">No customers registered.</td></tr>';
            } else {
                custTbody.innerHTML = this.customers.map(c => `
                    <tr>
                        <td class="mono"><strong>${c.customerCode}</strong></td>
                        <td><strong>${c.name}</strong></td>
                        <td>${c.gstNumber ? `<span class="badge" style="background: rgba(14, 165, 233, 0.12); color: #38bdf8; border: 1px solid rgba(14, 165, 233, 0.25); font-family: monospace;">${c.gstNumber}</span>` : '<span class="text-muted">—</span>'}</td>
                        <td>${c.email || '—'}</td>
                        <td>${c.address || '—'}</td>
                    </tr>
                `).join('');
            }
        }

        // Suppliers
        const suppTbody = document.querySelector('#suppliersTable tbody');
        if (suppTbody) {
            if (this.suppliers.length === 0) {
                suppTbody.innerHTML = '<tr><td colspan="5" class="text-center text-muted">No suppliers registered.</td></tr>';
            } else {
                const isAdmin = this.getCurrentUser()?.role === 'ROLE_ADMIN';
                suppTbody.innerHTML = this.suppliers.map(s => `
                    <tr>
                        <td class="mono"><strong>${s.supplierCode}</strong></td>
                        <td>${s.name}</td>
                        <td>${s.email || '—'}</td>
                        <td>${s.address || '—'}</td>
                        ${isAdmin ? `<td><button class="btn btn-outline btn-sm" onclick="app.openSupplierLoginModal(${Number(s.id)})">Create Login</button></td>` : ''}
                    </tr>
                `).join('');
            }
        }
    }

    renderSalesOrders() {
        const tbody = document.querySelector('#salesOrdersTable tbody');
        if (!tbody) return;

        let filtered = this.salesOrders;
        if (this.searchTerm.sales) {
            filtered = filtered.filter(so => 
                so.orderNumber.toLowerCase().includes(this.searchTerm.sales) || 
                so.customerCode.toLowerCase().includes(this.searchTerm.sales) ||
                so.productCode.toLowerCase().includes(this.searchTerm.sales)
            );
        }

        if (filtered.length === 0) {
            tbody.innerHTML = '<tr><td colspan="12" class="text-center text-muted">No sales orders found.</td></tr>';
            return;
        }

        tbody.innerHTML = filtered.map(so => {
            const unitPrice = parseFloat(so.unitPrice || 0);
            const product = this.products.find(p => p.code === so.productCode);
            const unitCost = so.unitCost != null ? parseFloat(so.unitCost) : (product ? parseFloat(product.standardCost || 0) : 0);
            const totalAmount = parseFloat(so.totalAmount || 0);
            const totalCost = so.totalCost != null ? parseFloat(so.totalCost) : (parseFloat(so.orderedQuantity || 0) * unitCost);
            const grossProfit = so.grossProfit != null ? parseFloat(so.grossProfit) : (totalAmount - totalCost);
            const marginPct = so.profitMarginPercentage != null ? parseFloat(so.profitMarginPercentage) : (totalAmount > 0 ? ((grossProfit / totalAmount) * 100) : 0);

            let profitBadge;
            if (so.status === 'DELIVERED') {
                const grossProfit = so.grossProfit != null ? parseFloat(so.grossProfit) : (totalAmount - totalCost);
                const marginPct = so.profitMarginPercentage != null ? parseFloat(so.profitMarginPercentage) : (totalAmount > 0 ? ((grossProfit / totalAmount) * 100) : 0);

                if (grossProfit > 0) {
                    profitBadge = `<span class="badge-profit">+₹${grossProfit.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (+${marginPct.toFixed(1)}%)</span>`;
                } else if (grossProfit < 0) {
                    profitBadge = `<span class="badge-loss">-₹${Math.abs(grossProfit).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (${marginPct.toFixed(1)}%)</span>`;
                } else {
                    profitBadge = `<span class="badge-even">₹0.00 (0.0%)</span>`;
                }
            } else {
                profitBadge = `<span class="badge" style="background: rgba(148, 163, 184, 0.1); color: #94a3b8; border: 1px solid rgba(148, 163, 184, 0.2);">Pending Dispatch</span>`;
            }

            let actionHtml;
            if (so.status === 'DELIVERED') {
                actionHtml = `<span class="badge badge-success" style="display: inline-flex; align-items: center; gap: 4px; padding: 6px 12px; font-size: 0.8rem; background: rgba(52, 211, 153, 0.15); color: #34d399; border: 1px solid rgba(52, 211, 153, 0.3); border-radius: 4px;">Deal Closed</span>`;
            } else if (so.status === 'CONFIRMED') {
                actionHtml = `
                    <div style="display: flex; gap: 6px; flex-wrap: wrap; align-items: center;">
                        <button class="btn btn-outline btn-sm" onclick="app.checkMrp(${so.id})">
                            Check MRP
                        </button>
                        <button class="btn btn-primary btn-sm" onclick="app.deliverSalesOrder(${so.id})">
                            Dispatch Order
                        </button>
                    </div>
                `;
            } else {
                actionHtml = `<span class="text-muted">—</span>`;
            }

            const cust = this.customers.find(c => c.customerCode === so.customerCode || c.id === so.customerId);
            const customerDisplay = cust 
                ? `<div><strong>${cust.name}</strong><br><small class="mono text-muted" style="font-size: 0.72rem;">${so.customerCode}${cust.gstNumber ? ` • <span style="color: #38bdf8;">${cust.gstNumber}</span>` : ''}</small></div>`
                : `<span class="mono"><strong>${so.customerCode}</strong></span>`;

            return `
                <tr>
                    <td class="mono"><strong>${so.orderNumber}</strong></td>
                    <td>${customerDisplay}</td>
                    <td><span class="badge badge-info">${so.productCode}</span></td>
                    <td><strong>${so.orderedQuantity} ${so.unit || ''}</strong></td>
                    <td>₹${unitPrice.toFixed(2)}</td>
                    <td class="text-muted">₹${unitCost.toFixed(2)}</td>
                    <td><strong>₹${totalAmount.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</strong></td>
                    <td class="text-muted">₹${totalCost.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</td>
                    <td>${profitBadge}</td>
                    <td>${this.getStatusBadge(so.status)}</td>
                    <td>${this.formatDateTime(so.createdAt)}</td>
                    <td>${actionHtml}</td>
                </tr>
            `;
        }).join('');
    }

    getRequirementActionAndStatus(m) {
        const order = this.salesOrders.find(so => so.id === m.salesOrderId || so.orderNumber === m.salesOrderNumber);
        if (order && (order.status === 'DELIVERED' || order.status === 'CANCELLED')) {
            return {
                statusBadge: '<span class="badge badge-success">DEAL CLOSED</span>',
                actionHtml: '<span class="badge badge-success">Dispatched & Fulfilled</span>'
            };
        }

        const shortage = parseFloat(m.shortageQuantity || 0);
        const required = parseFloat(m.requiredQuantity || 0);
        const product = this.products.find(p => p.code === m.productCode);
        const availableStock = product ? parseFloat(product.availableStock || 0) : 0;

        // 1. If released warehouse stock already covers the required sales demand
        if (availableStock >= required && required > 0) {
            return {
                statusBadge: '<span class="badge badge-success">STOCK READY</span>',
                actionHtml: `<button class="btn btn-outline btn-sm" onclick="app.switchTab('sales')" title="Sufficient stock ready. Go to Sales tab to dispatch.">Ready to Dispatch</button>`
            };
        }

        // 2. If initial calculation resulted in zero shortage
        if (shortage <= 0) {
            return {
                statusBadge: '<span class="badge badge-success">SUFFICIENT STOCK</span>',
                actionHtml: '<span class="text-muted">No Deficit</span>'
            };
        }

        // 3. Check for in-flight Purchase Orders placed specifically for this requirement or sales order
        const inFlightPos = this.purchaseOrders.filter(po => {
            if (po.status === 'RECEIVED' || po.status === 'CANCELLED') return false;
            if (po.notes && (
                (m.requirementNumber && po.notes.includes(m.requirementNumber)) ||
                (m.salesOrderNumber && po.notes.includes(m.salesOrderNumber))
            )) {
                return true;
            }
            return false;
        });

        if (inFlightPos.length > 0) {
            const firstPo = inFlightPos[0];
            return {
                statusBadge: '<span class="badge badge-warning">PO ISSUED</span>',
                actionHtml: `
                    <div style="display: inline-flex; align-items: center; gap: 6px; flex-wrap: wrap;">
                        <span class="badge badge-warning" style="display: inline-flex; align-items: center; gap: 4px; padding: 5px 8px; font-size: 0.75rem;">
                            PO Placed (${firstPo.poNumber})
                        </span>
                        <button class="btn btn-primary btn-sm" onclick="app.receiveLot(${firstPo.id})" title="Receive shipment at factory dock into Quarantine Bay">
                            Receive Stock
                        </button>
                    </div>
                `
            };
        }

        // 4. Check if chemical was received and is currently in Quarantine Bay awaiting lab QC release
        const quarantinedLots = this.materialLots.filter(l => 
            l.status === 'QUARANTINE' && l.productCode === m.productCode
        );
        if (quarantinedLots.length > 0) {
            return {
                statusBadge: '<span class="badge badge-info">IN QUARANTINE</span>',
                actionHtml: `
                    <button class="btn btn-outline btn-sm" onclick="app.switchTab('quality')" title="Shipment in Quarantine Bay. Complete QC assay test to release to warehouse.">
                        Test in Lab (${quarantinedLots[0].lotNumber})
                    </button>
                `
            };
        }

        // 5. Shortage flagged without any PO yet -> show + Issue PO button
        return {
            statusBadge: `<span class="badge badge-warning">SHORTAGE FLAGGED</span>`,
            actionHtml: `
                <button class="btn btn-primary btn-sm" onclick="app.openPoModalWithShortage('${m.productCode}', ${m.shortageQuantity}, '${m.requirementNumber || ''}', '${m.salesOrderNumber || ''}')">
                    + Issue PO
                </button>
            `
        };
    }

    renderProcurement() {
        // MRP Shortages
        const mrpTbody = document.querySelector('#mrpTable tbody');
        if (mrpTbody) {
            const activeShortages = this.materialRequirements.filter(m => {
                const shortage = parseFloat(m.shortageQuantity || 0);
                if (shortage <= 0) return false;
                const order = this.salesOrders.find(so => so.id === m.salesOrderId || so.orderNumber === m.salesOrderNumber);
                if (order && (order.status === 'DELIVERED' || order.status === 'CANCELLED')) return false;
                return true;
            });
            if (activeShortages.length === 0) {
                mrpTbody.innerHTML = '<tr><td colspan="9" class="text-center text-muted">No raw material shortages. All sales orders have sufficient stock or deals are closed.</td></tr>';
            } else {
                mrpTbody.innerHTML = activeShortages.map(m => {
                    const reqState = this.getRequirementActionAndStatus(m);
                    return `
                    <tr>
                        <td class="mono font-bold">${m.requirementNumber}</td>
                        <td class="mono">${m.salesOrderNumber}</td>
                        <td><span class="badge badge-info">${m.productCode}</span></td>
                        <td>${m.requiredQuantity} ${m.unit || ''}</td>
                        <td>${m.currentStockQuantity} ${m.unit || ''}</td>
                        <td><strong class="text-warning">${m.shortageQuantity} ${m.unit || ''}</strong></td>
                        <td>${reqState.statusBadge}</td>
                        <td>${this.formatDateTime(m.createdAt)}</td>
                        <td>${reqState.actionHtml}</td>
                    </tr>
                `;
                }).join('');
            }
        }

        // Purchase Orders
        const poTbody = document.querySelector('#purchaseOrdersTable tbody');
        if (poTbody) {
            let filtered = this.purchaseOrders;
            if (this.searchTerm.po) {
                filtered = filtered.filter(po => 
                    po.poNumber.toLowerCase().includes(this.searchTerm.po) || 
                    po.supplierCode.toLowerCase().includes(this.searchTerm.po) ||
                    po.productCode.toLowerCase().includes(this.searchTerm.po)
                );
            }

            if (filtered.length === 0) {
                poTbody.innerHTML = '<tr><td colspan="9" class="text-center text-muted">No purchase orders found.</td></tr>';
            } else {
                poTbody.innerHTML = filtered.map(po => `
                    <tr>
                        <td class="mono"><strong>${po.poNumber}</strong></td>
                        <td>${po.supplierCode}</td>
                        <td><span class="badge badge-info">${po.productCode}</span></td>
                        <td><strong>${po.orderedQuantity} ${po.unit || ''}</strong></td>
                        <td>₹${parseFloat(po.unitPrice || 0).toFixed(2)}</td>
                        <td><strong>₹${parseFloat(po.totalAmount || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</strong></td>
                        <td>${this.getStatusBadge(po.status)}</td>
                        <td>${this.formatDateTime(po.createdAt)}</td>
                        <td>
                            ${po.status !== 'RECEIVED' ? `
                                <button class="btn btn-primary btn-sm" onclick="app.receiveLot(${po.id})">
                                    Receive into Quarantine
                                </button>
                            ` : '<span class="text-muted">Received</span>'}
                        </td>
                    </tr>
                `).join('');
            }
        }
    }

    renderInventory() {
        const tbody = document.querySelector('#inventoryTable tbody');
        if (!tbody) return;

        let filtered = this.materialLots;
        if (this.currentLotFilter !== 'ALL') {
            filtered = this.materialLots.filter(l => l.status === this.currentLotFilter);
        }

        if (this.searchTerm.lots) {
            filtered = filtered.filter(l => 
                l.lotNumber.toLowerCase().includes(this.searchTerm.lots) || 
                l.productCode.toLowerCase().includes(this.searchTerm.lots) ||
                l.location.toLowerCase().includes(this.searchTerm.lots)
            );
        }

        if (filtered.length === 0) {
            tbody.innerHTML = '<tr><td colspan="8" class="text-center text-muted">No chemical lots found matching your filter.</td></tr>';
            return;
        }

        tbody.innerHTML = filtered.map(lot => {
            let actionHtml = '<span class="text-muted">—</span>';
            const sentToLab = this.isLotSentToLab(lot.id);

            if (lot.status === 'QUARANTINE') {
                if (sentToLab) {
                    actionHtml = `
                        <span class="badge badge-warning" style="display: inline-flex; align-items: center; gap: 4px; padding: 5px 8px; font-size: 0.75rem;" title="Sample sent to Quality Control Lab. Awaiting chemist assay test.">
                            In Lab Testing
                        </span>
                    `;
                } else {
                    actionHtml = `
                        <button class="btn btn-primary btn-sm" onclick="app.sendLotToQcLab(${lot.id})" title="Send lot sample to Quality Control Lab for analytical testing">
                            Send to Test
                        </button>
                    `;
                }
            } else if (lot.status === 'RELEASED') {
                actionHtml = `
                    <button class="btn btn-outline btn-sm" onclick="app.viewCoaByLotNumber('${lot.lotNumber}')" title="View official Certificate of Analysis (COA)">
                        View COA
                    </button>
                `;
            } else if (lot.status === 'REJECTED') {
                actionHtml = `<span class="badge badge-danger">Rejected</span>`;
            } else if (lot.status === 'CONSUMED') {
                actionHtml = `<span class="badge badge-info">Consumed</span>`;
            }

            return `
            <tr>
                <td class="mono"><strong>${lot.lotNumber}</strong></td>
                <td><span class="badge badge-info">${lot.productCode}</span></td>
                <td><strong>₹${parseFloat(lot.unitCost || 0).toFixed(2)}</strong></td>
                <td><span class="mono">${lot.location}</span></td>
                <td><strong>${lot.quantity} ${lot.unit || ''}</strong></td>
                <td>${this.getStatusBadge(lot.status)}</td>
                <td>${this.formatDateTime(lot.createdAt)}</td>
                <td>${actionHtml}</td>
            </tr>
        `;
        }).join('');
    }

    renderQuality() {
        const tbody = document.querySelector('#qcTable tbody');
        if (!tbody) return;

        const sentSet = this.getLotsSentToLab();
        
        // Quarantined lots that have been sent to the lab for testing
        const pendingLots = this.materialLots.filter(l => 
            l.status === 'QUARANTINE' && (sentSet.has(l.id) || sentSet.has(Number(l.id)))
        );

        let filteredQc = this.qcInspections;
        if (this.searchTerm.qc) {
            const term = this.searchTerm.qc.toLowerCase();
            filteredQc = filteredQc.filter(qc => 
                qc.inspectionNumber.toLowerCase().includes(term) || 
                qc.lotNumber.toLowerCase().includes(term) ||
                (qc.certificateOfAnalysisNumber && qc.certificateOfAnalysisNumber.toLowerCase().includes(term))
            );
        }

        let filteredPending = pendingLots;
        if (this.searchTerm.qc) {
            const term = this.searchTerm.qc.toLowerCase();
            filteredPending = filteredPending.filter(l =>
                l.lotNumber.toLowerCase().includes(term) ||
                (l.productCode && l.productCode.toLowerCase().includes(term))
            );
        }

        if (filteredQc.length === 0 && filteredPending.length === 0) {
            tbody.innerHTML = '<tr><td colspan="9" class="text-center text-muted">No QC inspections or pending lab samples. Click "Send to Test" on a Quarantined Lot in Warehouse, or "+ Run Lab QC Assay".</td></tr>';
            return;
        }

        // Render Pending "TO BE TESTED" rows
        const pendingHtml = filteredPending.map(lot => `
            <tr style="background: rgba(251, 191, 36, 0.06); border-left: 3px solid #fbbf24;">
                <td class="mono"><span class="badge badge-warning">QC-PENDING</span></td>
                <td class="mono font-bold">${lot.lotNumber} <span class="badge badge-info" style="font-size: 0.7rem;">${lot.productCode}</span></td>
                <td class="text-muted">—</td>
                <td class="text-muted">—</td>
                <td class="text-muted"><small>Awaiting Chemist</small></td>
                <td><span class="badge badge-warning">TO BE TESTED</span></td>
                <td class="text-muted"><small>Pending Assay</small></td>
                <td>${this.formatDateTime(lot.createdAt)}</td>
                <td>
                    <button class="btn btn-primary btn-sm" onclick="app.openQcModalWithLot(${lot.id})" title="Perform chemical assay and test purity/pH">
                        Run QC Test
                    </button>
                </td>
            </tr>
        `).join('');

        // Render Completed QC Inspections
        const completedHtml = filteredQc.map(qc => `
            <tr>
                <td class="mono"><strong>${qc.inspectionNumber}</strong></td>
                <td class="mono">${qc.lotNumber}</td>
                <td><strong>${qc.purityPercentage != null ? `${qc.purityPercentage}%` : '—'}</strong></td>
                <td>${qc.phValue != null ? `${qc.phValue}` : '—'}</td>
                <td>${qc.inspector || 'Dr. E. Vance'}</td>
                <td>${this.getStatusBadge(qc.status)}</td>
                <td><span class="mono font-bold text-success">${qc.certificateOfAnalysisNumber || '—'}</span></td>
                <td>${this.formatDateTime(qc.createdAt)}</td>
                <td>
                    ${qc.certificateOfAnalysisNumber ? `
                        <button class="btn btn-outline btn-sm" onclick="app.viewCoaById(${qc.id})">
                            View COA
                        </button>
                    ` : '<span class="text-muted">—</span>'}
                </td>
            </tr>
        `).join('');

        tbody.innerHTML = pendingHtml + completedHtml;
    }

    // --- Costing & Profit/Loss Methods ---
    renderCostingOrders() {
        const tbody = document.querySelector('#costingOrdersTable tbody');
        if (!tbody) return;

        if (this.salesOrders.length === 0) {
            tbody.innerHTML = '<tr><td colspan="12" class="text-center text-muted">No sales orders to analyze. Create a sales order to see deal margins.</td></tr>';
            return;
        }

        tbody.innerHTML = this.salesOrders.map(so => {
            const isDelivered = so.status === 'DELIVERED';
            const unitPrice = parseFloat(so.unitPrice || 0);
            const unitCost = parseFloat(so.unitCost || 0);
            const totalRevenue = parseFloat(so.totalAmount || 0);
            const totalCost = parseFloat(so.totalCost || 0);
            const grossProfit = parseFloat(so.grossProfit || 0);
            const marginPct = parseFloat(so.profitMarginPercentage || 0);

            return `
                <tr>
                    <td class="mono font-bold">${so.orderNumber}</td>
                    <td>${so.customerCode}</td>
                    <td><span class="badge badge-info">${so.productCode}</span></td>
                    <td><strong>${so.orderedQuantity} ${so.unit || ''}</strong></td>
                    <td>₹${unitPrice.toFixed(2)}</td>
                    <td class="text-muted">${isDelivered ? `₹${unitCost.toFixed(2)}` : '<span class="text-muted">—</span>'}</td>
                    <td><strong>₹${totalRevenue.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</strong></td>
                    <td class="text-muted">${isDelivered ? `₹${totalCost.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}` : '<span class="text-muted">—</span>'}</td>
                    <td>
                        ${isDelivered ? `
                            <span class="${grossProfit >= 0 ? 'badge-profit' : 'badge-loss'}">
                                ${grossProfit >= 0 ? '+' : '-'}₹${Math.abs(grossProfit).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                            </span>
                        ` : '<span class="badge" style="background: rgba(148, 163, 184, 0.1); color: #94a3b8; border: 1px solid rgba(148, 163, 184, 0.2);">Pending Dispatch</span>'}
                    </td>
                    <td>${isDelivered ? `<strong>${marginPct.toFixed(1)}%</strong>` : '<span class="text-muted">—</span>'}</td>
                    <td>${this.getStatusBadge(so.status)}</td>
                    <td>
                        <button class="btn btn-outline btn-sm" onclick="app.openOrderCostingModal(${so.id})">
                            View Tier Details
                        </button>
                    </td>
                </tr>
            `;
        }).join('');
    }

    async openOrderCostingModal(salesOrderId) {
        try {
            const data = await this.api(`/costing/sales-orders/${salesOrderId}`);
            if (!data) return;

            const existingOrder = this.salesOrders.find(so => so.id === salesOrderId || so.orderNumber === data.orderNumber);
            const isDelivered = existingOrder && existingOrder.status === 'DELIVERED';

            document.getElementById('modalCostingTitle').innerText = `Deal Costing Breakdown — ${data.orderNumber} (${data.customerCode || ''})`;
            document.getElementById('modalCostingRevenue').innerText = `₹${parseFloat(data.totalRevenue || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
            document.getElementById('modalCostingCogs').innerText = `₹${parseFloat(data.totalCogs || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
            document.getElementById('modalCostingUnitCost').innerText = `₹${parseFloat(data.blendedUnitCost || 0).toFixed(2)} / ${data.unit || 'unit'}`;

            const statusBadgeEl = document.getElementById('modalCostingOrderStatusBadge');
            if (statusBadgeEl) {
                statusBadgeEl.className = `badge ${isDelivered ? 'badge-success' : 'badge-info'}`;
                statusBadgeEl.innerText = isDelivered ? 'DELIVERED (REALIZED)' : 'ACTIVE / CONFIRMED';
            }

            const profitEl = document.getElementById('modalCostingProfit');
            const grossProfit = parseFloat(data.totalGrossProfit || 0);
            const marginPct = parseFloat(data.profitMarginPercentage || 0);
            if (profitEl) {
                if (grossProfit >= 0) {
                    profitEl.style.color = '#34d399';
                    profitEl.innerText = `+₹${grossProfit.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (+${marginPct.toFixed(1)}%)`;
                } else {
                    profitEl.style.color = '#f87171';
                    profitEl.innerText = `-₹${Math.abs(grossProfit).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (${marginPct.toFixed(1)}%)`;
                }
            }

            const storyBox = document.getElementById('modalCostingStoryBox');
            if (storyBox && data.tiers && data.tiers.length > 0) {
                const totalQty = parseFloat(data.orderedQuantity || 0);
                const sellPrice = parseFloat(data.unitSellPrice || 0);
                const totalRev = parseFloat(data.totalRevenue || 0);
                const unit = data.unit || 'unit';

                const tierLines = data.tiers.map((t, idx) => {
                    const tierQty = parseFloat(t.quantity || 0);
                    const unitCost = parseFloat(t.totalUnitCost || 0);
                    const unitProfit = sellPrice - unitCost;
                    const tierProfit = parseFloat(t.totalProfit || 0);
                    const tierName = t.tierName || `Tier ${idx + 1}`;

                    if (tierProfit >= 0) {
                        return `<div style="margin-bottom: 4px;">• <strong>${tierQty} ${unit}</strong> from <strong>${tierName}</strong> (Unit Cost: ₹${unitCost.toFixed(2)}) yielding <strong style="color: #34d399;">+₹${tierProfit.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} profit</strong> (+₹${unitProfit.toFixed(2)}/${unit})</div>`;
                    } else {
                        return `<div style="margin-bottom: 4px;">• <strong>${tierQty} ${unit}</strong> from <strong>${tierName}</strong> (Unit Cost: ₹${unitCost.toFixed(2)}) resulting in <strong style="color: #f87171;">-₹${Math.abs(tierProfit).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} variance / loss</strong> (-₹${Math.abs(unitProfit).toFixed(2)}/${unit})</div>`;
                    }
                }).join('');

                const netProfitColor = grossProfit >= 0 ? '#34d399' : '#f87171';
                const netProfitSign = grossProfit >= 0 ? '+' : '-';

                storyBox.innerHTML = `
                    <div style="margin-bottom: 8px;">
                        Order <strong>${data.orderNumber}</strong> demand of <strong>${totalQty} ${unit}</strong> @ <strong>₹${sellPrice.toFixed(2)}/${unit}</strong> (Total Revenue: <strong>₹${totalRev.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</strong>) ${isDelivered ? 'was dispatched and fulfilled across' : 'will be fulfilled across'} <strong>${data.tiers.length} cost tier${data.tiers.length > 1 ? 's' : ''}</strong>:
                    </div>
                    <div style="background: rgba(0,0,0,0.3); padding: 10px 14px; border-radius: 6px; border-left: 3px solid ${netProfitColor}; margin-bottom: 8px; font-family: 'JetBrains Mono', monospace; font-size: 0.85rem; line-height: 1.6;">
                        ${tierLines}
                    </div>
                    <div style="font-size: 0.9rem;">
                        ${isDelivered ? 'Net Realized Gross Profit (Dispatched):' : 'Projected Gross Profit (Pending Dispatch):'} <strong style="color: ${netProfitColor};">${netProfitSign}₹${Math.abs(grossProfit).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (${marginPct >= 0 ? '+' : ''}${marginPct.toFixed(1)}% margin)</strong>
                    </div>
                `;
            }

            const tbody = document.querySelector('#modalCostingTiersTable tbody');
            if (tbody && data.tiers) {
                tbody.innerHTML = data.tiers.map(t => {
                    const unitSellPrice = parseFloat(data.unitSellPrice || 0);
                    const unitProfit = unitSellPrice - parseFloat(t.totalUnitCost || 0);
                    const tierRevenue = parseFloat(t.quantity || 0) * unitSellPrice;
                    const tierProfit = parseFloat(t.totalProfit || 0);
                    const margin = tierRevenue > 0 ? (tierProfit / tierRevenue) * 100 : 0;

                    return `
                        <tr>
                            <td><strong>${t.tierName}</strong></td>
                            <td><span class="badge badge-info">${t.sourceDescription}</span></td>
                            <td><strong>${t.quantity} ${data.unit || ''}</strong></td>
                            <td>₹${parseFloat(t.totalUnitCost || 0).toFixed(2)}</td>
                            <td>₹${unitSellPrice.toFixed(2)}</td>
                            <td>
                                <strong style="color: ${unitProfit >= 0 ? '#34d399' : '#f87171'}">
                                    ${unitProfit >= 0 ? '+' : '-'}₹${Math.abs(unitProfit).toFixed(2)}
                                </strong>
                            </td>
                            <td>₹${parseFloat(t.totalCost || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</td>
                            <td>
                                <span class="${tierProfit >= 0 ? 'badge-profit' : 'badge-loss'}">
                                    ${tierProfit >= 0 ? '+' : '-'}₹${Math.abs(tierProfit).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (${margin.toFixed(1)}%)
                                </span>
                            </td>
                        </tr>
                    `;
                }).join('');
            }

            this.openModal('modalOrderCostingBreakdown');
        } catch (err) {}
    }

    // --- Badges & Formatting ---
    getStatusBadge(status) {
        if (!status) return '—';
        const str = status.toString();
        if (['RELEASED', 'APPROVED', 'PASSED', 'COMPLETED', 'DELIVERED', 'DISPATCHED'].includes(str)) {
            return `<span class="badge badge-success">${str}</span>`;
        }
        if (['QUARANTINE', 'PURCHASE_REQUISITION_RAISED', 'PROCESSING'].includes(str)) {
            return `<span class="badge badge-warning">${str}</span>`;
        }
        if (['REJECTED', 'FAILED', 'CANCELLED'].includes(str)) {
            return `<span class="badge badge-danger">${str}</span>`;
        }
        if (['CONSUMED'].includes(str)) {
            return `<span class="badge badge-info">${str}</span>`;
        }
        return `<span class="badge badge-info">${str}</span>`;
    }

    // --- Modal Helpers ---
    openModal(modalId) {
        const el = document.getElementById(modalId);
        if (el) el.classList.add('active');
    }

    closeModal(modalId) {
        const el = document.getElementById(modalId);
        if (el) el.classList.remove('active');
    }

    openSalesModal() {
        const custSelect = document.getElementById('soCustomerId');
        const prodSelect = document.getElementById('soProductId');
        const priceInput = document.getElementById('soUnitPrice');

        if (custSelect) {
            custSelect.innerHTML = this.customers.length > 0 
                ? this.customers.map(c => `<option value="${c.id}">${c.customerCode} — ${c.name}</option>`).join('')
                : '<option disabled>No customers registered. Add a customer first.</option>';
        }
        if (prodSelect) {
            prodSelect.innerHTML = this.products.length > 0
                ? this.products.map(p => `<option value="${p.id}">${p.code} — ${p.name} (₹${parseFloat(p.benchmarkSellingPrice || p.standardCost || 0).toFixed(2)}/${p.unitOfMeasure})</option>`).join('')
                : '<option disabled>No products registered. Add a chemical product first.</option>';
        }

        if (this.products.length > 0 && priceInput) {
            const firstProd = this.products[0];
            priceInput.value = parseFloat(firstProd.benchmarkSellingPrice || firstProd.standardCost || 18.00).toFixed(2);
        }

        this.openModal('modalSalesOrder');
        if (this.updateSalesFinancials) {
            this.updateSalesFinancials();
        }
    }

    openSalesModalWithProduct(productId) {
        this.openSalesModal();
        const prodSelect = document.getElementById('soProductId');
        const priceInput = document.getElementById('soUnitPrice');

        if (prodSelect && productId) {
            prodSelect.value = productId;
            const product = this.products.find(p => p.id === productId);
            if (product && priceInput) {
                priceInput.value = parseFloat(product.benchmarkSellingPrice || product.standardCost || 18.00).toFixed(2);
            }
        }
        if (this.updateSalesFinancials) {
            this.updateSalesFinancials();
        }
    }

    openPoModal() {
        const suppSelect = document.getElementById('poSupplierId');
        const prodSelect = document.getElementById('poProductId');
        const priceInput = document.getElementById('poUnitPrice');
        const notesInput = document.getElementById('poNotes');

        if (suppSelect) {
            suppSelect.innerHTML = this.suppliers.length > 0
                ? this.suppliers.map(s => `<option value="${s.id}">${s.supplierCode} — ${s.name}</option>`).join('')
                : '<option disabled>No suppliers registered. Add a supplier first.</option>';
        }
        if (prodSelect) {
            prodSelect.innerHTML = this.products.length > 0
                ? this.products.map(p => `<option value="${p.id}">${p.code} — ${p.name} (₹${parseFloat(p.rawMaterialCost || p.standardCost || 0).toFixed(2)}/${p.unitOfMeasure})</option>`).join('')
                : '<option disabled>No products registered.</option>';
        }
        if (this.products.length > 0 && priceInput) {
            const firstProd = this.products[0];
            priceInput.value = parseFloat(firstProd.rawMaterialCost || firstProd.standardCost || 8.00).toFixed(2);
        }
        if (notesInput) {
            notesInput.value = '';
        }

        this.openModal('modalPurchaseOrder');
    }

    openPoModalWithShortage(productCode, shortageQuantity, requirementNumber, salesOrderNumber) {
        this.openPoModal();
        const prodSelect = document.getElementById('poProductId');
        const qtyInput = document.getElementById('poQuantity');
        const priceInput = document.getElementById('poUnitPrice');
        const notesInput = document.getElementById('poNotes');

        if (prodSelect) {
            const prod = this.products.find(p => p.code === productCode);
            if (prod) {
                prodSelect.value = prod.id;
                if (priceInput) {
                    priceInput.value = parseFloat(prod.rawMaterialCost || prod.standardCost || 8.00).toFixed(2);
                }
            }
        }
        if (qtyInput && shortageQuantity) {
            qtyInput.value = shortageQuantity;
        }
        if (notesInput) {
            notesInput.value = `Fulfills requirement ${requirementNumber || ''} (${salesOrderNumber || ''})`;
        }
    }

    openQcModal() {
        const lotSelect = document.getElementById('qcLotId');
        if (lotSelect) {
            const quarantined = this.materialLots.filter(l => l.status === 'QUARANTINE');
            if (quarantined.length === 0) {
                lotSelect.innerHTML = this.materialLots.map(l => `<option value="${l.id}">${l.lotNumber} (${l.status})</option>`).join('');
            } else {
                lotSelect.innerHTML = quarantined.map(l => `<option value="${l.id}">${l.lotNumber} (${l.productCode} - ${l.quantity} ${l.unit})</option>`).join('');
            }
        }
        this.openModal('modalQcInspection');
    }

    getLotsSentToLab() {
        try {
            const raw = localStorage.getItem('chemical_factory_lots_sent_to_lab');
            return raw ? new Set(JSON.parse(raw)) : new Set();
        } catch (e) {
            return new Set();
        }
    }

    saveLotsSentToLab(set) {
        try {
            localStorage.setItem('chemical_factory_lots_sent_to_lab', JSON.stringify([...set]));
        } catch (e) {}
    }

    isLotSentToLab(lotId) {
        const set = this.getLotsSentToLab();
        return set.has(lotId) || set.has(Number(lotId));
    }

    sendLotToQcLab(lotId) {
        const lot = this.materialLots.find(l => l.id === lotId);
        const lotName = lot ? lot.lotNumber : `Lot #${lotId}`;
        
        // Add to lab queue
        const sentSet = this.getLotsSentToLab();
        sentSet.add(lotId);
        this.saveLotsSentToLab(sentSet);

        // DO NOT REDIRECT - stay on the Warehouse page
        this.showToast(`Sample of ${lotName} sent to Quality Lab for testing!`, 'info');
        this.logActivity(`Sample of ${lotName} dispatched from Quarantine Bay to Quality Control Lab. Added to lab queue as "TO BE TESTED".`, 'info');
        
        this.renderInventory();
        this.renderQuality();
    }

    openQcModalWithLot(lotId) {
        this.openQcModal();
        const lotSelect = document.getElementById('qcLotId');
        if (lotSelect) lotSelect.value = lotId;
    }

    viewCoaByLotNumber(lotNumber) {
        const qc = this.qcInspections.find(q => q.lotNumber === lotNumber);
        if (qc) {
            this.populateCoaModal(qc);
        } else {
            this.showToast(`No Certificate of Analysis found for lot ${lotNumber}`, 'info');
        }
    }

    viewCoaById(qcId) {
        const qc = this.qcInspections.find(q => q.id === qcId);
        if (qc) {
            this.populateCoaModal(qc);
        }
    }

    viewCoa(coaNumber, lotNumber, inspectionNumber, purity, phValue, createdAt) {
        this.populateCoaModal({
            certificateOfAnalysisNumber: coaNumber,
            lotNumber: lotNumber,
            inspectionNumber: inspectionNumber,
            purityPercentage: purity,
            phValue: phValue,
            createdAt: createdAt
        });
    }

    populateCoaModal(qc) {
        document.getElementById('coaCertNumber').innerText = qc.certificateOfAnalysisNumber || '—';
        document.getElementById('coaLotNumber').innerText = qc.lotNumber || '—';
        document.getElementById('coaInspectionNumber').innerText = qc.inspectionNumber || '—';
        document.getElementById('coaPurity').innerText = qc.purityPercentage != null ? `${qc.purityPercentage}% (Certified High Grade)` : '—';
        
        const phEl = document.getElementById('coaPh');
        if (phEl) {
            phEl.innerText = (qc.phValue !== undefined && qc.phValue !== null && qc.phValue !== '') ? `${qc.phValue}` : '—';
        }

        const chemistEl = document.getElementById('coaInspector');
        if (chemistEl) {
            chemistEl.innerText = qc.inspector || 'Dr. E. Vance (Chief Chemist)';
        }

        const chemistSigEl = document.getElementById('coaSignatureChemist');
        if (chemistSigEl) {
            chemistSigEl.innerText = qc.inspector || 'Dr. E. Vance (Chief Chemist)';
        }

        const certDateEl = document.getElementById('coaCertifiedAt');
        if (certDateEl) {
            const d = qc.createdAt ? new Date(qc.createdAt) : new Date();
            certDateEl.innerText = d.toLocaleString('en-US', {
                month: 'short', day: 'numeric', year: 'numeric',
                hour: '2-digit', minute: '2-digit', hour12: true
            });
        }

        this.openModal('modalCoa');
    }

    // --- Action Handlers ---
    async handleProductSubmit(e) {
        e.preventDefault();
        const rawMat = parseFloat(document.getElementById('prodRawMatCost')?.value || 0);
        const prodCost = parseFloat(document.getElementById('prodProdCost')?.value || 0);
        const benchmark = parseFloat(document.getElementById('prodBenchmarkPrice')?.value || 0);

        const payload = {
            code: document.getElementById('prodCode').value.trim(),
            name: document.getElementById('prodName').value.trim(),
            unitOfMeasure: document.getElementById('prodUom').value,
            rawMaterialCost: rawMat,
            productionCost: prodCost,
            standardCost: rawMat + prodCost,
            benchmarkSellingPrice: benchmark,
            rawMaterialsDescription: document.getElementById('prodRawMaterialsDesc')?.value?.trim() || ''
        };

        try {
            const res = await this.api('/products', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Chemical ${res.code} created!`, 'success');
            this.logActivity(`Registered new chemical product: ${res.code} (${res.name}) - Std Cost: ₹${res.standardCost}`, 'success');
            this.closeModal('modalProduct');
            document.getElementById('formProduct').reset();
            await this.loadAllData();
        } catch (err) {}
    }

    async handleCustomerSubmit(e) {
        e.preventDefault();
        const payload = {
            customerCode: document.getElementById('custCode').value.trim(),
            name: document.getElementById('custName').value.trim(),
            gstNumber: document.getElementById('custGst') ? document.getElementById('custGst').value.trim().toUpperCase() : null,
            email: document.getElementById('custEmail').value.trim(),
            address: document.getElementById('custAddress').value.trim()
        };

        try {
            const res = await this.api('/customers', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Customer ${res.customerCode} created!`, 'success');
            this.logActivity(`Onboarded customer: ${res.customerCode} (${res.name})`, 'info');
            this.closeModal('modalCustomer');
            document.getElementById('formCustomer').reset();
            await this.loadAllData();
        } catch (err) {}
    }

    async handleSupplierSubmit(e) {
        e.preventDefault();
        const payload = {
            supplierCode: document.getElementById('suppCode').value.trim(),
            name: document.getElementById('suppName').value.trim(),
            email: document.getElementById('suppEmail').value.trim(),
            address: document.getElementById('suppAddress') ? document.getElementById('suppAddress').value.trim() : null
        };

        try {
            const res = await this.api('/suppliers', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Supplier ${res.supplierCode} registered!`, 'success');
            this.logActivity(`Registered raw material supplier: ${res.supplierCode} (${res.name})`, 'info');
            this.closeModal('modalSupplier');
            document.getElementById('formSupplier').reset();
            await this.loadAllData();
        } catch (err) {}
    }

    // --- Supplier portal logins (admin only; enforced by the server) ---
    openSupplierLoginModal(supplierId) {
        const supplier = this.suppliers.find(s => s.id === supplierId);
        if (!supplier) return;
        document.getElementById('formSupplierLogin').reset();
        document.getElementById('supplierLoginSupplierId').value = supplier.id;
        document.getElementById('supplierLoginCompany').innerText = `${supplier.name} (${supplier.supplierCode})`;
        document.getElementById('supplierLoginEmail').value = supplier.email || '';
        this.openModal('modalSupplierLogin');
    }

    async handleSupplierLoginSubmit(e) {
        e.preventDefault();
        const payload = {
            role: 'ROLE_SUPPLIER',
            supplierId: parseInt(document.getElementById('supplierLoginSupplierId').value),
            fullName: document.getElementById('supplierLoginName').value.trim(),
            email: document.getElementById('supplierLoginEmail').value.trim(),
            password: document.getElementById('supplierLoginPassword').value
        };
        try {
            const res = await this.api('/admin/users', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Supplier login created for ${res.email}`, 'success');
            this.logActivity(`Created supplier portal login ${res.email} (${res.companyName})`, 'info');
            this.closeModal('modalSupplierLogin');
            document.getElementById('formSupplierLogin').reset();
        } catch (err) {}
    }

    async handleSalesOrderSubmit(e) {
        e.preventDefault();
        const customerId = parseInt(document.getElementById('soCustomerId').value);
        const productId = parseInt(document.getElementById('soProductId').value);

        if (isNaN(customerId) || isNaN(productId)) {
            this.showToast('Please select a valid customer and product.', 'error');
            return;
        }

        const payload = {
            customerId: customerId,
            productId: productId,
            orderedQuantity: parseFloat(document.getElementById('soQuantity').value),
            unitPrice: parseFloat(document.getElementById('soUnitPrice').value)
        };

        try {
            const res = await this.api('/sales-orders', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Sales Order ${res.orderNumber} confirmed!`, 'success');
            this.logActivity(`Sales order created: ${res.orderNumber} for ${res.orderedQuantity} ${res.unit} of ${res.productCode} (Revenue: ₹${res.totalAmount})`, 'success');
            this.closeModal('modalSalesOrder');
            await this.loadAllData();
        } catch (err) {}
    }

    async handlePoSubmit(e) {
        e.preventDefault();
        const supplierId = parseInt(document.getElementById('poSupplierId').value);
        const productId = parseInt(document.getElementById('poProductId').value);

        if (isNaN(supplierId) || isNaN(productId)) {
            this.showToast('Please select a valid supplier and product.', 'error');
            return;
        }

        const notesInput = document.getElementById('poNotes');
        const payload = {
            supplierId: supplierId,
            productId: productId,
            orderedQuantity: parseFloat(document.getElementById('poQuantity').value),
            unitPrice: parseFloat(document.getElementById('poUnitPrice').value),
            notes: (notesInput && notesInput.value.trim()) ? notesInput.value.trim() : null
        };

        try {
            const res = await this.api('/purchase-orders', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Purchase Order ${res.poNumber} issued successfully!`, 'success');
            this.logActivity(`Issued Purchase Order ${res.poNumber} to supplier ${res.supplierCode} (Qty: ${res.orderedQuantity} ${res.unit}, Total: ₹${res.totalAmount})`, 'info');
            this.closeModal('modalPurchaseOrder');
            await this.loadAllData();
        } catch (err) {}
    }

    async handleQcSubmit(e) {
        e.preventDefault();
        const lotId = parseInt(document.getElementById('qcLotId').value);
        if (isNaN(lotId)) {
            this.showToast('Please select a valid lot to inspect.', 'error');
            return;
        }

        const payload = {
            materialLotId: lotId,
            purityPercentage: parseFloat(document.getElementById('qcPurity').value),
            phValue: parseFloat(document.getElementById('qcPh').value),
            inspector: document.getElementById('qcInspector').value,
            status: document.getElementById('qcVerdict').value
        };

        try {
            const res = await this.api('/qc-inspections', { method: 'POST', body: JSON.stringify(payload) });
            
            // Remove lot from pending lab queue
            const sentSet = this.getLotsSentToLab();
            sentSet.delete(lotId);
            sentSet.delete(Number(lotId));
            this.saveLotsSentToLab(sentSet);

            if (res.status === 'PASSED') {
                this.showToast(`QC PASSED! Minted Certificate of Analysis: ${res.certificateOfAnalysisNumber}`, 'success');
                this.logActivity(`QC Lab PASSED lot ${res.lotNumber} (${res.purityPercentage}% purity, pH ${res.phValue}). Minted COA: ${res.certificateOfAnalysisNumber}. Lot RELEASED to active warehouse stock.`, 'success');
            } else {
                this.showToast(`QC FAILED. Lot marked REJECTED.`, 'error');
                this.logActivity(`QC Lab REJECTED lot ${res.lotNumber}. Status set to REJECTED.`, 'danger');
            }
            this.closeModal('modalQcInspection');
            await this.loadAllData();
        } catch (err) {}
    }

    async checkMrp(salesOrderId) {
        const order = this.salesOrders.find(s => s.id === salesOrderId);
        if (order && order.status === 'DELIVERED') {
            this.showToast(`Order ${order.orderNumber} is already dispatched and fulfilled! Deal closed.`, 'info');
            return;
        }

        try {
            this.logActivity(`Running MRP inventory check for Sales Order ID ${salesOrderId}...`, 'info');
            const res = await this.api(`/material-requirements/${salesOrderId}`);
            
            await this.loadAllData();

            // Backend returns List<MaterialRequirementResponse>
            const requirements = Array.isArray(res) ? res : (res ? [res] : []);
            const firstReq = requirements[0] || {};
            
            const totalShortage = requirements.reduce((sum, r) => sum + parseFloat(r.shortageQuantity || 0), 0);
            const stock = parseFloat(firstReq.currentStockQuantity || 0);
            const req = parseFloat(firstReq.requiredQuantity || (order ? order.orderedQuantity : 0));
            const unit = firstReq.unit || (order ? order.unit : '');
            const orderNum = firstReq.salesOrderNumber || (order ? order.orderNumber : `Order #${salesOrderId}`);
            const prodCode = firstReq.productCode || (order ? order.productCode : '');

            if (totalShortage <= 0) {
                this.showToast(`Stock Ready: Sufficient stock available (${stock} ${unit}) to fulfill Order ${orderNum}!`, 'success');
                this.logActivity(`MRP: Order ${orderNum} has NO shortage. Warehouse stock (${stock} ${unit}) covers demand (${req} ${unit}). Ready to dispatch.`, 'success');
            } else {
                this.showToast(`MRP Shortage: Deficit of ${totalShortage} ${unit} for ${orderNum}. Redirecting to Procurement to place PO...`, 'warning');
                this.logActivity(`MRP Shortage: Order ${orderNum} requires ${totalShortage} ${unit} of ${prodCode}. Please place Purchase Order.`, 'warning');
                this.switchTab('procurement');
            }
        } catch (err) {
            this.showToast(err.message || 'Failed to check MRP', 'error');
        }
    }

    async deliverSalesOrder(salesOrderId) {
        try {
            this.logActivity(`Dispatching and fulfilling Sales Order ID ${salesOrderId}...`, 'info');
            const res = await this.api(`/sales-orders/${salesOrderId}/deliver`, { method: 'POST' });
            this.showToast(`Sales Order ${res.orderNumber} dispatched! Inventory deducted.`, 'success');
            this.logActivity(`Dispatched order ${res.orderNumber} to customer ${res.customerCode}. Fulfill quantity: ${res.orderedQuantity} ${res.unit}. Profit: ₹${res.grossProfit}.`, 'success');
            await this.loadAllData();
        } catch (err) {
            this.showToast(err.message || 'Failed to dispatch sales order', 'error');
            this.logActivity(`Dispatch failed for Sales Order ID ${salesOrderId}: ${err.message}`, 'error');
        }
    }

    async receiveLot(purchaseOrderId) {
        try {
            const res = await this.api('/inventory/receive', {
                method: 'POST',
                body: JSON.stringify({ purchaseOrderId })
            });
            this.showToast(`Shipment received! Lot ${res.lotNumber} placed in QUARANTINE`, 'warning');
            this.logActivity(`Dock received PO #${purchaseOrderId}. Generated internal lot: ${res.lotNumber} in QUARANTINE_BAY.`, 'warning');
            await this.loadAllData();
            this.switchTab('inventory');
        } catch (err) {}
    }

    // --- System Data Reset ---
    openResetModal() {
        this.openModal('modalResetConfirm');
    }

    async executeReset() {
        const btn = document.getElementById('btnConfirmReset');
        if (btn) {
            btn.disabled = true;
            btn.innerText = 'Clearing Factory Data...';
        }

        try {
            await this.api('/system/reset', { method: 'POST' });
            this.showToast('Factory reset: Standard chemical catalog re-initialized!', 'success');
            this.logActivity('System reset: Reset database and re-seeded fixed chemical manufacturing catalog.', 'warning');
            this.closeModal('modalResetConfirm');
            await this.loadAllData();
            this.switchTab('dashboard');
        } catch (err) {
            this.showToast(`Reset failed: ${err.message}`, 'error');
        } finally {
            if (btn) {
                btn.disabled = false;
                btn.innerHTML = 'Yes, Reset Everything';
            }
        }
    }

    async resetSystemData() {
        this.openResetModal();
    }

    // --- Helpers ---
    showToast(message, type = 'info') {
        const container = document.getElementById('toastContainer');
        if (!container) return;

        const toast = document.createElement('div');
        toast.className = `toast toast-${type}`;
        toast.innerHTML = `<span>${message}</span>`;
        container.appendChild(toast);

        setTimeout(() => {
            toast.style.opacity = '0';
            setTimeout(() => toast.remove(), 300);
        }, 4000);
    }

    logActivity(msg, level = 'info') {
        const container = document.getElementById('activityLogs');
        if (!container) return;

        const now = new Date().toLocaleTimeString();
        const entry = document.createElement('div');
        entry.className = `log-entry log-${level}`;
        entry.innerHTML = `<span class="log-time">${now}</span><span class="log-msg">${msg}</span>`;
        container.insertBefore(entry, container.firstChild);
    }

    updateConnectionStatus(isOnline) {
        const dot = document.getElementById('serverStatusDot');
        const text = document.getElementById('serverStatusText');
        if (dot && text) {
            dot.className = `status-indicator ${isOnline ? 'online' : 'offline'}`;
            text.innerText = isOnline ? 'Backend Online' : 'Server Offline';
        }
    }
}

// Initialize Application on DOM Ready
let app;
document.addEventListener('DOMContentLoaded', () => {
    app = new ChemicalFactoryApp();
    window.app = app;
});
