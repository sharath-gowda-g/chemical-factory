/**
 * Chemical Factory — Enterprise Operations Console
 * Vanilla JS Application communicating with Spring Boot REST APIs
 */

const API_BASE = '/api/v1';

/**
 * The add modals for products, customers and suppliers double as edit modals.
 * `locked` fields identify the record and cannot be changed once it exists.
 */
const ENTITY_FORMS = {
    product: {
        modal: 'modalProduct', form: 'formProduct', title: 'modalProductTitle', submit: 'btnProductSubmit',
        activeGroup: 'prodActiveGroup', active: 'prodActive', locked: ['prodCode', 'prodUom'],
        list: 'products', endpoint: '/products', codeField: 'code',
        createTitle: 'Register Manufactured Chemical Product / Recipe', createSubmit: 'Save Chemical Product',
        editTitle: 'Edit Chemical Product',
        fill: p => ({
            prodCode: p.code, prodUom: p.unitOfMeasure, prodName: p.name,
            prodRawMatCost: p.rawMaterialCost, prodProdCost: p.productionCost,
            prodBenchmarkPrice: p.benchmarkSellingPrice, prodRawMaterialsDesc: p.rawMaterialsDescription,
            prodHsnCode: p.hsnCode,
            prodType: p.productType || 'BOTH',
            prodGstRate: p.gstRate != null ? String(Number(p.gstRate)) : '18'
        })
    },
    customer: {
        modal: 'modalCustomer', form: 'formCustomer', title: 'modalCustomerTitle', submit: 'btnCustomerSubmit',
        activeGroup: 'custActiveGroup', active: 'custActive', locked: ['custCode'],
        list: 'customers', endpoint: '/customers', codeField: 'customerCode',
        createTitle: 'Register Customer Account', createSubmit: 'Save Customer',
        editTitle: 'Edit Customer Account',
        fill: c => ({
            custCode: c.customerCode, custName: c.name, custGst: c.gstNumber,
            custEmail: c.email, custAddress: c.address,
            // The response carries the effective state (explicit, or derived from the GSTIN). Keep
            // "From GSTIN" selected when it matches the GSTIN so a later GSTIN change still applies.
            custStateCode: c.stateCode && c.stateCode !== String(c.gstNumber || '').slice(0, 2) ? c.stateCode : ''
        })
    },
    supplier: {
        modal: 'modalSupplier', form: 'formSupplier', title: 'modalSupplierTitle', submit: 'btnSupplierSubmit',
        activeGroup: 'suppActiveGroup', active: 'suppActive', locked: ['suppCode'],
        list: 'suppliers', endpoint: '/suppliers', codeField: 'supplierCode',
        createTitle: 'Register Approved Chemical Vendor', createSubmit: 'Save Supplier',
        editTitle: 'Edit Chemical Vendor',
        fill: s => ({
            suppCode: s.supplierCode, suppName: s.name, suppEmail: s.email,
            suppAddress: s.address, suppDistanceKm: s.distanceKm
        })
    }
};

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
        this.invoices = [];
        this.outstandingReport = null;
        this.recipes = [];
        this.productionBatches = [];
        this.currentBatchFilter = 'ALL';
        // Recipe editor: product id of the recipe being edited (null = new recipe)
        this.editingRecipeProductId = null;
        // Batch targeted by the "Complete batch" modal, recipe targeted by the delete confirmation
        this.completeBatchId = null;
        this.deleteRecipeProductId = null;
        // Batch shown in the detail modal (refreshed after actions taken from it)
        this.batchDetailId = null;
        this.currentLotFilter = 'ALL';
        this.currentInvoiceFilter = 'ALL';
        // Invoice shown in the tax-invoice modal ({ invoice } or { salesOrderId } when none is issued yet)
        this.invoiceView = null;
        // Invoice targeted by the "Record payment" modal
        this.paymentInvoiceId = null;

        // Edit mode of the product / customer / supplier modals (null = creating a new record)
        this.editingIds = { product: null, customer: null, supplier: null };
        // Order targeted by the shared "Cancel with reason" modal: { kind: 'sales' | 'po', id }
        this.cancelTarget = null;

        // Order line editors: the chemicals each editor may offer ('so' = sales order, 'po' = purchase order)
        this.lineChoices = { so: [], po: [] };
        // "Issue PO for this shortage": { productId, productCode, quantity } while the PO modal is in that mode
        this.poShortage = null;
        this.poOffers = [];
        this.poCatalogRequest = 0;
        // Multi-line purchase order shown in the per-line receive modal
        this.receivingPoId = null;
        this.receiveInFlight = false;
        // SENT purchase order targeted by the "Accept for Supplier" modal
        this.acceptTargetPoId = null;

        // Administration tab
        this.adminUsers = [];
        this.resetPasswordUserId = null;
        this.audit = { page: 0, size: 50, totalPages: 0, totalElements: 0 };
        
        // Search filters
        this.searchTerm = {
            products: '',
            sales: '',
            po: '',
            lots: '',
            qc: '',
            invoices: '',
            batches: ''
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

        // Invoice status filter buttons
        document.querySelectorAll('.invoice-filter').forEach(btn => {
            btn.addEventListener('click', () => {
                document.querySelectorAll('.invoice-filter').forEach(b => b.classList.remove('active'));
                btn.classList.add('active');
                this.currentInvoiceFilter = btn.dataset.filter;
                this.renderInvoices();
            });
        });

        // Production batch status filter buttons
        document.querySelectorAll('.batch-filter').forEach(btn => {
            btn.addEventListener('click', () => {
                document.querySelectorAll('.batch-filter').forEach(b => b.classList.remove('active'));
                btn.classList.add('active');
                this.currentBatchFilter = btn.dataset.filter;
                this.renderProductionBatches();
            });
        });

        // Production: plan / complete batches, recipe editor
        document.getElementById('btnOpenPlanBatch')?.addEventListener('click', () => this.openPlanBatchModal());
        document.getElementById('btnOpenRecipeModal')?.addEventListener('click', () => this.openRecipeModal());
        document.getElementById('formPlanBatch')?.addEventListener('submit', (e) => this.handlePlanBatchSubmit(e));
        document.getElementById('pbProductId')?.addEventListener('change', () => this.onPlanBatchProductChange());
        document.getElementById('pbQuantity')?.addEventListener('input', () => this.updatePlanBatchPreview());
        document.getElementById('formCompleteBatch')?.addEventListener('submit', (e) => this.handleCompleteBatchSubmit(e));
        document.getElementById('cbActualQty')?.addEventListener('input', () => this.updateCompleteBatchPreview());
        document.getElementById('formRecipe')?.addEventListener('submit', (e) => this.handleRecipeSubmit(e));
        document.getElementById('recipeProductId')?.addEventListener('change', () => {
            this.updateRecipeOutputUnit();
            this.refreshRecipeLineOptions();
        });
        document.getElementById('btnRecipeAddLine')?.addEventListener('click', () => this.addRecipeLine());
        const recipeLines = document.getElementById('recipeLinesContainer');
        recipeLines?.addEventListener('change', (e) => {
            if (e.target.classList.contains('recipe-line-product')) this.refreshRecipeLineOptions();
        });
        recipeLines?.addEventListener('click', (e) => {
            const btn = e.target.closest('.btn-line-remove');
            if (btn) this.removeRecipeLine(btn.closest('.recipe-line-row'));
        });

        // Search Inputs
        document.getElementById('searchBatches')?.addEventListener('input', (e) => {
            this.searchTerm.batches = e.target.value.toLowerCase().trim();
            this.renderProductionBatches();
        });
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
        document.getElementById('searchInvoices')?.addEventListener('input', (e) => {
            this.searchTerm.invoices = e.target.value.toLowerCase().trim();
            this.renderInvoices();
        });

        // Modal Openers
        document.getElementById('btnOpenProductModal')?.addEventListener('click', () => this.openEntityModal('product'));
        document.getElementById('btnOpenCustomerModal')?.addEventListener('click', () => this.openEntityModal('customer'));
        document.getElementById('btnOpenSupplierModal')?.addEventListener('click', () => this.openEntityModal('supplier'));
        document.getElementById('btnOpenSalesModal')?.addEventListener('click', () => this.openSalesModal());
        document.getElementById('btnOpenPoModal')?.addEventListener('click', () => this.openPoModal());
        document.getElementById('poSupplierId')?.addEventListener('change', () => this.onPoSupplierChange());
        document.getElementById('btnOpenQcModal')?.addEventListener('click', () => this.openQcModal());

        // Form Submissions
        document.getElementById('formProduct')?.addEventListener('submit', (e) => this.handleProductSubmit(e));
        document.getElementById('formCustomer')?.addEventListener('submit', (e) => this.handleCustomerSubmit(e));
        document.getElementById('formSupplier')?.addEventListener('submit', (e) => this.handleSupplierSubmit(e));
        document.getElementById('formSupplierLogin')?.addEventListener('submit', (e) => this.handleSupplierLoginSubmit(e));
        document.getElementById('formReceiveDetails')?.addEventListener('submit', (e) => this.handleReceiveDetailsSubmit(e));
        document.getElementById('formSupplierCatalog')?.addEventListener('submit', (e) => this.handleSupplierCatalogSubmit(e));
        document.getElementById('formSalesOrder')?.addEventListener('submit', (e) => this.handleSalesOrderSubmit(e));
        document.getElementById('formPurchaseOrder')?.addEventListener('submit', (e) => this.handlePoSubmit(e));
        document.getElementById('formQcInspection')?.addEventListener('submit', (e) => this.handleQcSubmit(e));
        document.getElementById('formCancelOrder')?.addEventListener('submit', (e) => this.handleCancelOrderSubmit(e));
        document.getElementById('formAcceptPo')?.addEventListener('submit', (e) => this.handleAcceptPoSubmit(e));
        document.getElementById('formInvoicePayment')?.addEventListener('submit', (e) => this.handleInvoicePaymentSubmit(e));
        // Printing the invoice hides everything else (see .print-invoice in style.css)
        window.addEventListener('afterprint', () => document.body.classList.remove('print-invoice'));
        document.getElementById('cancelReason')?.addEventListener('input', (e) => {
            const counter = document.getElementById('cancelReasonCount');
            if (counter) counter.innerText = e.target.value.length;
        });

        // Administration tab (admin only; the server enforces this too)
        document.getElementById('formAdminResetPassword')?.addEventListener('submit', (e) => this.handleAdminResetPasswordSubmit(e));
        document.getElementById('btnReloadUsers')?.addEventListener('click', () => this.loadAdminUsers());
        document.getElementById('formAuditFilter')?.addEventListener('submit', (e) => {
            e.preventDefault();
            this.loadAuditLog(0);
        });
        document.getElementById('btnAuditClear')?.addEventListener('click', () => {
            document.getElementById('formAuditFilter').reset();
            this.loadAuditLog(0);
        });
        document.getElementById('btnAuditPrev')?.addEventListener('click', () => this.loadAuditLog(this.audit.page - 1));
        document.getElementById('btnAuditNext')?.addEventListener('click', () => this.loadAuditLog(this.audit.page + 1));

        // Smart QC Purity validation
        document.getElementById('qcPurity')?.addEventListener('input', (e) => {
            const val = parseFloat(e.target.value || 0);
            const verdictSelect = document.getElementById('qcVerdict');
            if (verdictSelect) {
                verdictSelect.value = val >= 95.0 ? 'PASSED' : 'FAILED';
            }
        });

        // Sales order and purchase order line editors (one row per chemical)
        [['so', 'soLinesContainer', 'btnSoAddLine'], ['po', 'poLinesContainer', 'btnPoAddLine']].forEach(([kind, containerId, addBtnId]) => {
            const container = document.getElementById(containerId);
            container?.addEventListener('change', (e) => {
                const row = e.target.closest('.order-line-row');
                if (row && e.target.classList.contains('line-product')) {
                    this.applyLineDefaults(kind, row);
                    this.refreshLineOptions(kind);
                }
                this.updateLineTotals(kind);
            });
            container?.addEventListener('input', () => this.updateLineTotals(kind));
            container?.addEventListener('click', (e) => {
                const btn = e.target.closest('.btn-line-remove');
                if (btn) this.removeOrderLine(kind, btn.closest('.order-line-row'));
            });
            document.getElementById(addBtnId)?.addEventListener('click', () => this.addOrderLine(kind));
        });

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
            if (isNaN(date.getTime())) return `<span class="mono">${this.esc(isoString)}</span>`;
            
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
            return `<span class="mono">${this.esc(isoString)}</span>`;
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
            production: ['Production Batches & Recipes', 'Plan and run production batches from recipes, trace raw material lots and track yield and unit cost'],
            partners: ['Customer & Supplier Registry', 'Accounts placing chemical demand and certified raw material vendors'],
            sales: ['Customer Sales Orders (Demand Intake)', 'Track sales contracts triggering MRP calculations and production'],
            invoices: ['GST Invoices & Payments', 'Tax invoices for delivered orders, customer payments and receivables ageing'],
            procurement: ['Material Requirement Planning (MRP) & Purchase Orders', 'Auto-calculate shortages and issue approved supplier replenishment POs'],
            inventory: ['Factory Inventory & Quarantine Bay', 'Segregation zone for incoming raw chemicals and released active stock'],
            quality: ['Quality Control (QC) & COA Lab', 'Perform analytical assay tests, verify purity/pH, and issue release certificates'],
            costing: ['Profit & Loss Ledger (P&L)', 'Sales order profitability, gross margins, and multi-lot FIFO cost audits'],
            admin: ['Administration', 'User accounts, sign-in lockouts and the security audit trail']
        };

        if (titles[tabId]) {
            document.getElementById('pageTitle').innerText = titles[tabId][0];
            document.getElementById('pageDescription').innerText = titles[tabId][1];
        }

        if (tabId === 'costing') {
            this.renderCostingOrders();
        }
        if (tabId === 'admin' && this.isAdmin()) {
            this.loadAdminData();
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

    /** Logout button: revokes all of the user's sessions server-side, then signs out locally. */
    logout() {
        Account.logout();
    }

    isAdmin() {
        return this.getCurrentUser()?.role === 'ROLE_ADMIN';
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
        // quietStatuses: HTTP statuses the caller handles itself (no toast), e.g. [404] for "not found yet".
        const { quietStatuses = [], ...fetchOptions } = options;
        options = fetchOptions;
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
                // Missing, invalid or expired token: the session is over and there is nothing
                // to revoke server-side, so just clear it locally.
                Account.clearSession();
                window.location.href = '/login.html';
                throw new Error('Authentication required. Please sign in.');
            }
            if (res.status === 403) {
                // Signed in, but this role may not perform the action: keep the session.
                throw new Error('You do not have permission to perform this action.');
            }

            const json = await res.json();
            if (!res.ok) {
                const fieldErrors = json.validationErrors ? Object.values(json.validationErrors).join('; ') : '';
                const msg = fieldErrors || json.message || json.errors?.join(', ') || 'API request failed';
                const error = new Error(msg);
                error.status = res.status;
                throw error;
            }
            return json.data;
        } catch (err) {
            if (err.status != null && quietStatuses.includes(err.status)) throw err;
            this.showToast(err.message, 'error');
            this.logActivity(`Error on ${endpoint}: ${err.message}`, 'danger');
            throw err;
        }
    }

    // --- Load All Data ---
    async loadAllData(silent = false) {
        try {
            const [products, customers, suppliers, salesOrders, purchaseOrders, lots, qc, mrp, costing, invoices, outstanding, recipes, batches] = await Promise.allSettled([
                this.api('/products'),
                this.api('/customers'),
                this.api('/suppliers'),
                this.api('/sales-orders'),
                this.api('/purchase-orders'),
                this.api('/inventory/lots'),
                this.api('/qc-inspections'),
                this.api('/material-requirements'),
                this.api('/costing/sales-orders'),
                this.api('/invoices'),
                this.api('/invoices/outstanding'),
                this.api('/recipes'),
                this.api('/production-batches')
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
            if (invoices.status === 'fulfilled') this.invoices = invoices.value || [];
            if (outstanding.status === 'fulfilled') this.outstandingReport = outstanding.value || null;
            if (recipes.status === 'fulfilled') this.recipes = recipes.value || [];
            if (batches.status === 'fulfilled') this.productionBatches = batches.value || [];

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
        this.renderInvoices();
        this.renderProduction();
    }

    renderKPIs() {
        const prodEl = document.getElementById('kpiTotalProducts') || document.getElementById('kpiProducts');
        if (prodEl) prodEl.innerText = this.products.length;

        const partEl = document.getElementById('kpiPartners');
        if (partEl) partEl.innerText = `${this.customers.length} / ${this.suppliers.length}`;

        const soEl = document.getElementById('kpiConfirmedOrders') || document.getElementById('kpiSalesOrders');
        if (soEl) soEl.innerText = this.salesOrders.length;

        const poEl = document.getElementById('kpiOpenPo') || document.getElementById('kpiPurchaseOrders');
        if (poEl) poEl.innerText = this.purchaseOrders.filter(p => this.isPoOpen(p)).length;

        const mrpEl = document.getElementById('kpiMrpShortages');
        if (mrpEl) {
            const openShortages = this.materialRequirements.filter(m => {
                const shortage = parseFloat(m.shortageQuantity || 0);
                if (shortage <= 0) return false;
                
                // Do not count closed or cancelled orders
                const order = this.salesOrders.find(so => so.id === m.salesOrderId || so.orderNumber === m.salesOrderNumber);
                if (order && (order.status === 'DELIVERED' || order.status === 'CANCELLED')) return false;

                const hasInFlightPo = this.purchaseOrders.some(po =>
                    this.isPoOpen(po) &&
                    this.orderLines(po).some(l => l.productCode === m.productCode && !this.isLineReceived(l))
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
                    <td class="mono"><strong>${this.esc(p.code)}</strong></td>
                    <td><strong>${this.esc(p.name)}</strong></td>
                    <td><strong class="text-success" style="font-size: 0.95rem;">${avail.toLocaleString('en-IN')} ${this.esc(p.unitOfMeasure)}</strong></td>
                    <td>₹${stdCost.toFixed(2)}</td>
                    <td>₹${benchmarkPrice.toFixed(2)}</td>
                    <td><strong class="text-warning">₹${inventoryValue.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</strong></td>
                    <td><span class="badge badge-success">RELEASED / READY</span></td>
                    <td>
                        ${!this.isActiveRecord(p) ? this.inactiveBadge(p) : this.isSellable(p) ? `<button class="btn btn-primary btn-sm" onclick="app.openSalesModalWithProduct(${Number(p.id)})">
                            Create Deal
                        </button>` : this.productTypeBadge(p)}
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
            tbody.innerHTML = `<tr><td colspan="11" class="text-center text-muted">No matching chemicals found. <button class="btn btn-outline btn-sm ml-2" onclick="app.openEntityModal('product')">+ Register Chemical</button></td></tr>`;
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
            const active = this.isActiveRecord(p);
            const uom = this.esc(p.unitOfMeasure);

            return `
                <tr>
                    <td class="mono"><strong>${this.esc(p.code)}</strong></td>
                    <td><strong>${this.esc(p.name)}</strong> ${this.productTypeBadge(p)} ${this.inactiveBadge(p)}<small class="line-codes">HSN ${this.esc(p.hsnCode || '—')} · GST ${this.esc(p.gstRate != null ? this.fmtRate(p.gstRate) : '—')}</small></td>
                    <td><span class="badge badge-info">${uom}</span></td>
                    <td>₹${rawMat.toFixed(2)}</td>
                    <td>₹${prodCost.toFixed(2)}</td>
                    <td><strong class="text-warning">₹${stdCost.toFixed(2)}</strong></td>
                    <td><strong>₹${benchmarkPrice.toFixed(2)}</strong></td>
                    <td>
                        <span class="${stdProfit >= 0 ? 'badge-profit' : 'badge-loss'}">
                            ${stdProfit >= 0 ? '+' : '-'}₹${Math.abs(stdProfit).toFixed(2)} (${stdMargin}%)
                        </span>
                    </td>
                    <td><span class="text-muted" style="font-size: 0.85rem;">${this.esc(p.rawMaterialsDescription || '—')}</span></td>
                    <td>
                        <strong style="color: ${avail > 0 ? '#34d399' : '#f87171'}">${avail.toLocaleString('en-IN')} ${uom}</strong>
                        ${quar > 0 ? `<br><small style="color: #fbbf24;">(${quar.toLocaleString('en-IN')} in QC)</small>` : ''}
                    </td>
                    <td style="white-space: nowrap;">
                        ${active && this.isSellable(p) ? `<button class="btn btn-primary btn-sm" onclick="app.openSalesModalWithProduct(${Number(p.id)})">
                            Create Deal
                        </button>` : ''}
                        <button class="btn btn-outline btn-sm" onclick="app.openEntityModal('product', ${Number(p.id)})">Edit</button>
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
                custTbody.innerHTML = '<tr><td colspan="7" class="text-center text-muted">No customers registered.</td></tr>';
            } else {
                custTbody.innerHTML = this.customers.map(c => `
                    <tr>
                        <td class="mono"><strong>${this.esc(c.customerCode)}</strong></td>
                        <td><strong>${this.esc(c.name)}</strong> ${this.inactiveBadge(c)}</td>
                        <td>${c.gstNumber ? `<span class="badge" style="background: rgba(14, 165, 233, 0.12); color: #38bdf8; border: 1px solid rgba(14, 165, 233, 0.25); font-family: monospace;">${this.esc(c.gstNumber)}</span>` : '<span class="text-muted">—</span>'}</td>
                        <td>${c.stateName || c.stateCode ? `${this.esc(c.stateName || '—')}${c.stateCode ? `<small class="line-codes">Code ${this.esc(c.stateCode)}</small>` : ''}` : '<span class="text-muted">—</span>'}</td>
                        <td>${this.esc(c.email || '—')}</td>
                        <td>${this.esc(c.address || '—')}</td>
                        <td><button class="btn btn-outline btn-sm" onclick="app.openEntityModal('customer', ${Number(c.id)})">Edit</button></td>
                    </tr>
                `).join('');
            }
        }

        // Suppliers
        const suppTbody = document.querySelector('#suppliersTable tbody');
        if (suppTbody) {
            if (this.suppliers.length === 0) {
                suppTbody.innerHTML = '<tr><td colspan="6" class="text-center text-muted">No suppliers registered.</td></tr>';
            } else {
                const isAdmin = this.getCurrentUser()?.role === 'ROLE_ADMIN';
                suppTbody.innerHTML = this.suppliers.map(s => `
                    <tr>
                        <td class="mono"><strong>${this.esc(s.supplierCode)}</strong></td>
                        <td>${this.esc(s.name)} ${this.inactiveBadge(s)}</td>
                        <td>${this.esc(s.email || '—')}</td>
                        <td>${s.distanceKm != null ? parseFloat(s.distanceKm) + ' km' : '—'}</td>
                        <td style="white-space: nowrap;">
                            <button class="btn btn-outline btn-sm" onclick="app.openSupplierCatalog(${Number(s.id)})">Catalog</button>
                            <button class="btn btn-outline btn-sm" onclick="app.openEntityModal('supplier', ${Number(s.id)})">Edit</button>
                        </td>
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
            const term = this.searchTerm.sales;
            filtered = filtered.filter(so =>
                (so.orderNumber || '').toLowerCase().includes(term) ||
                (so.customerCode || '').toLowerCase().includes(term) ||
                this.orderLines(so).some(l => (l.productCode || '').toLowerCase().includes(term))
            );
        }

        if (filtered.length === 0) {
            tbody.innerHTML = '<tr><td colspan="12" class="text-center text-muted">No sales orders found.</td></tr>';
            return;
        }

        tbody.innerHTML = filtered.map(so => {
            const lines = this.orderLines(so);
            const single = lines.length === 1 ? lines[0] : null;
            const totalAmount = parseFloat(so.totalAmount || 0);
            // Header totals cover every line; the per-line sums are only a fallback for older responses.
            const totalCost = so.totalCost != null
                ? parseFloat(so.totalCost)
                : lines.reduce((sum, l) => sum + parseFloat(l.lineCost || 0), 0);

            let unitCostCell;
            if (single) {
                const product = this.products.find(p => p.code === single.productCode);
                const unitCost = single.unitCost != null ? parseFloat(single.unitCost) : (product ? parseFloat(product.standardCost || 0) : 0);
                unitCostCell = `₹${unitCost.toFixed(2)}`;
            } else {
                unitCostCell = '<span title="Varies by line">varies</span>';
            }

            let profitBadge;
            if (so.status === 'DELIVERED') {
                const grossProfit = so.grossProfit != null ? parseFloat(so.grossProfit) : (totalAmount - totalCost);
                const marginPct = so.profitMarginPercentage != null ? parseFloat(so.profitMarginPercentage) : (totalAmount > 0 ? ((grossProfit / totalAmount) * 100) : 0);

                if (grossProfit > 0) {
                    profitBadge = `<span class="badge-profit">+${this.fmtMoney(grossProfit)} (+${marginPct.toFixed(1)}%)</span>`;
                } else if (grossProfit < 0) {
                    profitBadge = `<span class="badge-loss">-${this.fmtMoney(Math.abs(grossProfit))} (${marginPct.toFixed(1)}%)</span>`;
                } else {
                    profitBadge = `<span class="badge-even">₹0.00 (0.0%)</span>`;
                }
            } else {
                profitBadge = `<span class="badge" style="background: rgba(148, 163, 184, 0.1); color: #94a3b8; border: 1px solid rgba(148, 163, 184, 0.2);">Pending Dispatch</span>`;
            }

            let actionHtml;
            if (so.status === 'DELIVERED') {
                const invoice = this.invoiceForSalesOrder(so.id);
                const invoiceBtn = invoice
                    ? `<button class="btn btn-outline btn-sm" onclick="app.openInvoiceForSalesOrder(${Number(so.id)})" title="${this.esc(invoice.invoiceNumber)}">View Invoice</button>`
                    : `<button class="btn btn-primary btn-sm" onclick="app.openInvoiceForSalesOrder(${Number(so.id)})" title="Delivered before invoicing existed: issue a GST invoice">Issue Invoice</button>`;
                actionHtml = `
                    <div style="display: flex; gap: 6px; flex-wrap: wrap; align-items: center;">
                        <span class="badge badge-success" style="display: inline-flex; align-items: center; gap: 4px; padding: 6px 12px; font-size: 0.8rem; background: rgba(52, 211, 153, 0.15); color: #34d399; border: 1px solid rgba(52, 211, 153, 0.3); border-radius: 4px;">Deal Closed</span>
                        ${invoiceBtn}
                    </div>`;
            } else if (so.status === 'CONFIRMED') {
                actionHtml = `
                    <div style="display: flex; gap: 6px; flex-wrap: wrap; align-items: center;">
                        <button class="btn btn-outline btn-sm" onclick="app.checkMrp(${Number(so.id)})">
                            Check MRP
                        </button>
                        <button class="btn btn-primary btn-sm" onclick="app.deliverSalesOrder(${Number(so.id)})" title="${lines.length > 1 ? `Ships all ${lines.length} chemicals` : 'Ship this order'}">
                            Dispatch Order
                        </button>
                        <button class="btn btn-outline btn-sm" onclick="app.openCancelOrderModal('sales', ${Number(so.id)})" style="border-color: rgba(239, 68, 68, 0.4); color: #f87171;">
                            Cancel
                        </button>
                    </div>
                `;
            } else {
                actionHtml = `<span class="text-muted">—</span>`;
            }

            const cust = this.customers.find(c => c.customerCode === so.customerCode || c.id === so.customerId);
            const customerDisplay = cust 
                ? `<div><strong>${this.esc(cust.name)}</strong><br><small class="mono text-muted" style="font-size: 0.72rem;">${this.esc(so.customerCode)}${cust.gstNumber ? ` • <span style="color: #38bdf8;">${this.esc(cust.gstNumber)}</span>` : ''}</small></div>`
                : `<span class="mono"><strong>${this.esc(so.customerCode)}</strong></span>`;

            return `
                <tr>
                    <td class="mono"><strong>${this.esc(so.orderNumber)}</strong></td>
                    <td>${customerDisplay}</td>
                    <td>${this.orderChemicalCell(so)}</td>
                    <td>${this.orderQuantityCell(so)}</td>
                    <td>${this.orderUnitPriceCell(so)}</td>
                    <td class="text-muted">${unitCostCell}</td>
                    <td><strong>${this.fmtMoney(totalAmount)}</strong></td>
                    <td class="text-muted">${this.fmtMoney(totalCost)}</td>
                    <td>${profitBadge}</td>
                    <td>${this.statusCell(so)}</td>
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
            if (!this.isPoOpen(po)) return false;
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
            // Goods can only be received once the supplier has accepted the order.
            const nextStep = this.isPoReceivable(firstPo)
                ? `<button class="btn btn-primary btn-sm" onclick="app.receivePo(${Number(firstPo.id)})" title="Receive shipment at factory dock into Quarantine Bay">
                            Receive Stock
                        </button>`
                : `<button class="btn btn-outline btn-sm" onclick="app.openPoDetail(${Number(firstPo.id)})" title="Waiting for the supplier to accept this purchase order">
                            Awaiting Supplier
                        </button>`;
            return {
                statusBadge: '<span class="badge badge-warning">PO ISSUED</span>',
                actionHtml: `
                    <div style="display: inline-flex; align-items: center; gap: 6px; flex-wrap: wrap;">
                        <span class="badge badge-warning" style="display: inline-flex; align-items: center; gap: 4px; padding: 5px 8px; font-size: 0.75rem;">
                            PO Placed (${this.esc(firstPo.poNumber)})
                        </span>
                        ${nextStep}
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
                        Test in Lab (${this.esc(quarantinedLots[0].lotNumber)})
                    </button>
                `
            };
        }

        // 5. Shortage flagged without any PO yet -> show + Issue PO button
        return {
            statusBadge: `<span class="badge badge-warning">SHORTAGE FLAGGED</span>`,
            actionHtml: `
                <button class="btn btn-primary btn-sm" onclick="app.issuePoForRequirement(${Number(m.id)})">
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
                        <td class="mono font-bold">${this.esc(m.requirementNumber)}</td>
                        <td class="mono">${this.esc(m.salesOrderNumber)}</td>
                        <td><span class="badge badge-info">${this.esc(m.productCode)}</span></td>
                        <td>${this.esc(m.requiredQuantity)} ${this.esc(m.unit || '')}</td>
                        <td>${this.esc(m.currentStockQuantity)} ${this.esc(m.unit || '')}</td>
                        <td><strong class="text-warning">${this.esc(m.shortageQuantity)} ${this.esc(m.unit || '')}</strong></td>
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
                const term = this.searchTerm.po;
                filtered = filtered.filter(po =>
                    (po.poNumber || '').toLowerCase().includes(term) ||
                    (po.supplierCode || '').toLowerCase().includes(term) ||
                    (po.supplierName || '').toLowerCase().includes(term) ||
                    this.orderLines(po).some(l => (l.productCode || '').toLowerCase().includes(term))
                );
            }

            if (filtered.length === 0) {
                poTbody.innerHTML = '<tr><td colspan="9" class="text-center text-muted">No purchase orders found.</td></tr>';
            } else {
                poTbody.innerHTML = filtered.map(po => `
                    <tr>
                        <td class="mono"><strong>${this.esc(po.poNumber)}</strong></td>
                        <td>${this.esc(po.supplierCode)}${po.supplierName ? `<small class="line-codes">${this.esc(po.supplierName)}</small>` : ''}</td>
                        <td>${this.orderChemicalCell(po)}</td>
                        <td>${this.orderQuantityCell(po)}</td>
                        <td>${this.orderUnitPriceCell(po)}</td>
                        <td><strong>${this.fmtMoney(po.totalAmount)}</strong></td>
                        <td>${this.poStatusCell(po)}${this.poReceiptProgress(po)}</td>
                        <td>${this.formatDateTime(po.createdAt)}</td>
                        <td>${this.purchaseOrderActions(po)}</td>
                    </tr>
                `).join('');
            }
        }
    }

    /**
     * Receipt caption for a partly received purchase order: "2 / 3 lines received" for multi-line
     * orders, "40 / 100 L received" for a single line delivered in parts.
     */
    poReceiptProgress(po) {
        const lines = this.orderLines(po);
        if (lines.length === 0 || !this.isPoOpen(po)) return '';
        if (lines.length === 1) {
            const l = lines[0];
            const got = parseFloat(l.receivedQuantity || 0);
            return got > 0 && !this.isLineReceived(l)
                ? `<small class="cancel-reason">${this.fmtQty(got)} / ${this.fmtQty(l.orderedQuantity)} ${this.esc(l.unit || '')} received</small>`
                : '';
        }
        const received = lines.filter(l => this.isLineReceived(l)).length;
        const started = lines.some(l => parseFloat(l.receivedQuantity || 0) > 0);
        return started ? `<small class="cancel-reason">${received} / ${lines.length} lines fully received</small>` : '';
    }

    purchaseOrderActions(po) {
        const detailsBtn = `<button class="btn btn-outline btn-sm" onclick="app.openPoDetail(${Number(po.id)})" title="Supplier response, shipment and per-line receipts">Details</button>`;
        let receiveBtn = '';
        if (this.isPoReceivable(po)) {
            const lines = this.orderLines(po);
            const pending = lines.filter(l => !this.isLineReceived(l)).length;
            receiveBtn = lines.length > 1
                ? `<button class="btn btn-primary btn-sm" onclick="app.openPoReceiveModal(${Number(po.id)})" title="Receive each chemical of this PO separately">
                    Receive Lines (${pending} open)
               </button>`
                : `<button class="btn btn-primary btn-sm" onclick="app.receiveLot(${Number(po.id)})">
                    Receive into Quarantine
               </button>`;
        }
        // Staff can record a supplier's acceptance (e.g. agreed by phone) while the order is still SENT.
        const acceptBtn = po.status === 'SENT'
            ? `<button class="btn btn-outline btn-sm" onclick="app.openAcceptPoModal(${Number(po.id)})" title="Record the supplier's acceptance on its behalf">
                    Accept for Supplier
               </button>`
            : '';
        // A purchase order can only be cancelled before the supplier ships it (SENT or ACCEPTED).
        const cancelBtn = this.isPoCancellable(po)
            ? `<button class="btn btn-outline btn-sm" onclick="app.openCancelOrderModal('po', ${Number(po.id)})" style="border-color: rgba(239, 68, 68, 0.4); color: #f87171;">
                    Cancel
               </button>`
            : '';
        return `
            <div style="display: flex; gap: 6px; flex-wrap: wrap; align-items: center;">
                ${receiveBtn}
                ${acceptBtn}
                ${cancelBtn}
                ${detailsBtn}
            </div>
        `;
    }

    // --- Purchase order life cycle: SENT -> ACCEPTED / REJECTED -> SHIPPED -> PARTIALLY_RECEIVED -> RECEIVED (or CANCELLED) ---
    /** Goods can be received once the supplier has accepted the order. */
    isPoReceivable(po) {
        return !!po && ['ACCEPTED', 'SHIPPED', 'PARTIALLY_RECEIVED'].includes(po.status);
    }

    /** Still on order: placed and not yet fully received, rejected or cancelled. */
    isPoOpen(po) {
        return !!po && ['SENT', 'ACCEPTED', 'SHIPPED', 'PARTIALLY_RECEIVED'].includes(po.status);
    }

    isPoCancellable(po) {
        return !!po && (po.status === 'SENT' || po.status === 'ACCEPTED');
    }

    /** Badge for a purchase order status, with a plain-language label. */
    poStatusBadge(status) {
        const styles = {
            SENT: ['badge-warning', 'Awaiting supplier'],
            ACCEPTED: ['badge-info', 'Accepted'],
            SHIPPED: ['badge-info', 'Shipped'],
            PARTIALLY_RECEIVED: ['badge-warning', 'Partly received'],
            RECEIVED: ['badge-success', 'Received'],
            REJECTED: ['badge-danger', 'Rejected by supplier'],
            CANCELLED: ['badge-danger', 'Cancelled']
        };
        const style = styles[status];
        if (!style) return this.getStatusBadge(status);
        return `<span class="badge ${style[0]}" title="${this.esc(status)}">${style[1]}</span>`;
    }

    /** PO status badge plus the most useful caption: delivery date, shipment, rejection or cancellation reason. */
    poStatusCell(po) {
        const badge = this.poStatusBadge(po.status);
        let caption = '';
        if (po.status === 'REJECTED' && po.rejectionReason) {
            caption = `Reason: ${this.esc(po.rejectionReason)}`;
        } else if (po.status === 'CANCELLED' && po.cancellationReason) {
            caption = `Reason: ${this.esc(po.cancellationReason)}`;
        } else if (po.status === 'SHIPPED' && po.shipmentReference) {
            caption = `Ref: ${this.esc(po.shipmentReference)}`;
        } else if (['ACCEPTED', 'SHIPPED'].includes(po.status) && po.expectedDeliveryDate) {
            caption = `Due ${this.esc(po.expectedDeliveryDate)}`;
        }
        return caption ? `${badge}<small class="cancel-reason">${caption}</small>` : badge;
    }

    /** Quantity still to be delivered on a purchase order line. */
    lineOutstanding(line) {
        if (line.outstandingQuantity != null) return Math.max(0, parseFloat(line.outstandingQuantity) || 0);
        if (line.fullyReceived === true) return 0;
        return Math.max(0, parseFloat(line.orderedQuantity || 0) - parseFloat(line.receivedQuantity || 0));
    }

    /** Read-only view of a purchase order: supplier response, shipment and per-line receipts. */
    openPoDetail(purchaseOrderId) {
        const po = this.purchaseOrders.find(p => p.id === purchaseOrderId);
        if (!po) return;
        document.getElementById('poDetailTitle').innerText = `Purchase Order ${po.poNumber}`;

        const row = (label, value) => value == null || value === '' ? '' : `
            <tr><th style="width: 34%;">${label}</th><td>${value}</td></tr>`;
        const order = po.sourceSalesOrderId != null ? this.salesOrders.find(so => so.id === po.sourceSalesOrderId) : null;
        const salesRef = po.sourceSalesOrderId != null
            ? `For sales order ${order ? `<strong class="mono">${this.esc(order.orderNumber)}</strong> (#${Number(po.sourceSalesOrderId)})` : `#${Number(po.sourceSalesOrderId)}`}`
            : null;
        document.querySelector('#poDetailTable tbody').innerHTML = [
            row('Status', this.poStatusBadge(po.status)),
            row('Supplier', `<span class="mono">${this.esc(po.supplierCode)}</span>${po.supplierName ? ` — ${this.esc(po.supplierName)}` : ''}`),
            row('Ordered', po.createdAt ? this.formatDateTime(po.createdAt) : (po.orderDate ? this.esc(po.orderDate) : null)),
            row('Total', this.fmtMoney(po.totalAmount)),
            row('Source', salesRef),
            row('Delivery date', po.expectedDeliveryDate ? this.esc(po.expectedDeliveryDate) : null),
            row('Accepted at', po.acceptedAt ? this.formatDateTime(po.acceptedAt) : null),
            row('Supplier note', po.supplierNote ? this.esc(po.supplierNote) : null),
            row('Rejected at', po.rejectedAt ? this.formatDateTime(po.rejectedAt) : null),
            row('Rejection reason', po.status === 'REJECTED' || po.rejectionReason
                ? (po.rejectionReason ? `<span style="color: var(--danger);">${this.esc(po.rejectionReason)}</span>` : null) : null),
            row('Shipped at', po.shippedAt ? this.formatDateTime(po.shippedAt) : null),
            row('Shipment reference', po.shipmentReference ? `<span class="mono">${this.esc(po.shipmentReference)}</span>` : null),
            row('Cancellation reason', po.status === 'CANCELLED' && po.cancellationReason ? this.esc(po.cancellationReason) : null),
            row('Notes', po.notes ? this.esc(po.notes) : null)
        ].join('');

        const lines = this.orderLines(po);
        document.querySelector('#poDetailLinesTable tbody').innerHTML = lines.length === 0
            ? '<tr><td colspan="6" class="text-center text-muted">No lines.</td></tr>'
            : lines.map(l => {
                const unit = this.esc(l.unit || '');
                const outstanding = this.lineOutstanding(l);
                return `
                <tr>
                    <td class="mono">${this.esc(l.lineNumber)}</td>
                    <td><span class="badge badge-info">${this.esc(l.productCode)}</span> ${this.esc(l.productName || '')}</td>
                    <td>${this.fmtQty(l.orderedQuantity)} ${unit}</td>
                    <td>${this.fmtQty(l.receivedQuantity)} ${unit}</td>
                    <td><strong${outstanding > 0 ? ' class="text-warning"' : ''}>${this.fmtQty(outstanding)} ${unit}</strong></td>
                    <td>${this.fmtMoney(l.lineAmount)}</td>
                </tr>`;
            }).join('');
        this.openModal('modalPoDetail');
    }

    /** Staff record the supplier's acceptance (with its delivery date) for a SENT purchase order. */
    openAcceptPoModal(purchaseOrderId) {
        const po = this.purchaseOrders.find(p => p.id === purchaseOrderId);
        if (!po || po.status !== 'SENT') return;
        this.acceptTargetPoId = purchaseOrderId;
        document.getElementById('acceptPoTitle').innerText = `Accept ${po.poNumber} for Supplier`;
        document.getElementById('acceptPoDescription').innerText =
            `Record that ${po.supplierName || po.supplierCode} accepted the order for ${this.orderSummaryText(po)} (e.g. agreed by phone). ` +
            'Goods can be received once it is accepted.';
        document.getElementById('formAcceptPo').reset();
        const dateInput = document.getElementById('acceptDeliveryDate');
        dateInput.min = this.todayIso();
        if (po.expectedDeliveryDate && po.expectedDeliveryDate >= dateInput.min) dateInput.value = po.expectedDeliveryDate;
        this.openModal('modalAcceptPo');
        dateInput.focus();
    }

    async handleAcceptPoSubmit(e) {
        e.preventDefault();
        if (this.acceptTargetPoId == null) return;
        const deliveryDate = document.getElementById('acceptDeliveryDate').value;
        const note = document.getElementById('acceptNote').value.trim();
        if (!deliveryDate) {
            this.showToast('Please enter the delivery date agreed with the supplier.', 'error');
            return;
        }
        if (deliveryDate < this.todayIso()) {
            this.showToast('The delivery date cannot be in the past.', 'error');
            return;
        }
        const id = this.acceptTargetPoId;
        const body = { deliveryDate };
        if (note) body.note = note;
        const btn = document.getElementById('btnAcceptPoSubmit');
        if (btn) btn.disabled = true;
        try {
            const res = await this.api(`/purchase-orders/${Number(id)}/accept`, { method: 'POST', body: JSON.stringify(body) });
            this.showToast(`Purchase order ${res.poNumber} accepted for delivery on ${res.expectedDeliveryDate || deliveryDate}.`, 'success');
            this.logActivity(`Recorded supplier acceptance of ${res.poNumber} (delivery ${res.expectedDeliveryDate || deliveryDate}).`, 'info');
            this.closeModal('modalAcceptPo');
            this.acceptTargetPoId = null;
            await this.loadAllData();
        } catch (err) {
        } finally {
            if (btn) btn.disabled = false;
        }
    }

    /** Today's date as YYYY-MM-DD in the browser's local time zone. */
    todayIso() {
        const d = new Date();
        return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    }

    renderInventory() {
        const tbody = document.querySelector('#inventoryTable tbody');
        if (!tbody) return;

        let filtered = this.materialLots;
        if (this.currentLotFilter !== 'ALL') {
            filtered = this.materialLots.filter(l => l.status === this.currentLotFilter);
        }

        if (this.searchTerm.lots) {
            const term = this.searchTerm.lots;
            filtered = filtered.filter(l =>
                (l.lotNumber || '').toLowerCase().includes(term) ||
                (l.productCode || '').toLowerCase().includes(term) ||
                (l.location || '').toLowerCase().includes(term) ||
                (l.poNumber || '').toLowerCase().includes(term)
            );
        }

        if (filtered.length === 0) {
            tbody.innerHTML = '<tr><td colspan="8" class="text-center text-muted">No chemical lots found matching your filter.</td></tr>';
            return;
        }

        tbody.innerHTML = filtered.map(lot => {
            const lotId = Number(lot.id);
            let actionHtml = '';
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
                        <button class="btn btn-primary btn-sm" onclick="app.sendLotToQcLab(${lotId})" title="Send lot sample to Quality Control Lab for analytical testing">
                            Send to Test
                        </button>
                    `;
                }
            } else if (lot.status === 'RELEASED') {
                actionHtml = `
                    <button class="btn btn-outline btn-sm" onclick="app.viewCoaForLot(${lotId})" title="View official Certificate of Analysis (COA)">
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
                <td class="mono"><strong>${this.esc(lot.lotNumber)}</strong>${lot.poNumber ? `<small class="line-codes">${this.esc(lot.poNumber)}</small>` : ''}${lot.productionBatchId != null ? `<small class="line-codes">${this.esc(this.madeByBatchText(lot.productionBatchId))}</small>` : ''}</td>
                <td><span class="badge badge-info">${this.esc(lot.productCode)}</span></td>
                <td><strong>₹${parseFloat(lot.unitCost || 0).toFixed(2)}</strong></td>
                <td><span class="mono">${this.esc(lot.location)}</span></td>
                <td><strong>${this.esc(lot.quantity)} ${this.esc(lot.unit || '')}</strong></td>
                <td>${this.getStatusBadge(lot.status)}${this.expiryCaption(lot)}</td>
                <td>${this.formatDateTime(lot.createdAt)}</td>
                <td>
                    <div style="display: flex; gap: 6px; flex-wrap: wrap; align-items: center;">
                        ${actionHtml}
                        <button class="btn btn-outline btn-sm" onclick="app.openLotHistory(${lotId})" title="Stock movements and the orders that consumed this lot">
                            History
                        </button>
                    </div>
                </td>
            </tr>
        `;
        }).join('');
    }

    viewCoaForLot(lotId) {
        const lot = this.materialLots.find(l => l.id === lotId);
        if (lot) this.viewCoaByLotNumber(lot.lotNumber);
    }

    // --- Lot history: stock movements and the sales orders that consumed the lot ---
    async openLotHistory(lotId) {
        const lot = this.materialLots.find(l => l.id === lotId);
        const unit = lot?.unit || '';
        document.getElementById('lotHistoryTitle').innerText = `Lot History — ${lot ? lot.lotNumber : `Lot #${lotId}`}`;
        document.getElementById('lotHistorySummary').innerText = lot
            ? [
                `${lot.productCode || ''}`,
                lot.status,
                `${lot.quantity} ${unit} on hand`.trim(),
                lot.location,
                lot.poNumber ? `received on ${lot.poNumber}` : null,
                lot.productionBatchId != null ? this.madeByBatchText(lot.productionBatchId) : null,
                lot.manufacturingDate ? `manufactured ${lot.manufacturingDate}` : null,
                lot.expiryDate ? `expires ${lot.expiryDate}` : null
            ].filter(Boolean).join(' · ')
            : '';

        const movementsBody = document.querySelector('#lotMovementsTable tbody');
        const allocationsBody = document.querySelector('#lotAllocationsTable tbody');
        movementsBody.innerHTML = '<tr><td colspan="7" class="text-center text-muted">Loading movements...</td></tr>';
        allocationsBody.innerHTML = '<tr><td colspan="6" class="text-center text-muted">Loading allocations...</td></tr>';
        this.openModal('modalLotHistory');

        const [movements, allocations] = await Promise.allSettled([
            this.api(`/inventory/lots/${Number(lotId)}/movements`),
            this.api(`/inventory/lots/${Number(lotId)}/allocations`)
        ]);

        if (movements.status === 'fulfilled') {
            const rows = movements.value || [];
            movementsBody.innerHTML = rows.length === 0
                ? '<tr><td colspan="7" class="text-center text-muted">No stock movements recorded for this lot.</td></tr>'
                : rows.map(m => {
                    const qty = parseFloat(m.quantity || 0);
                    const qtyHtml = qty > 0
                        ? `<strong class="qty-in">+${this.fmtQty(qty)}</strong>`
                        : qty < 0 ? `<strong class="qty-out">−${this.fmtQty(Math.abs(qty))}</strong>` : '<strong>0</strong>';
                    return `
                        <tr>
                            <td>${this.formatDateTime(m.occurredAt)}</td>
                            <td>${this.movementBadge(m.movementType)}</td>
                            <td>${qtyHtml} ${this.esc(unit)}</td>
                            <td><strong>${m.balanceAfter != null ? this.fmtQty(m.balanceAfter) : '—'}</strong> ${this.esc(unit)}</td>
                            <td>${this.referenceLabel(m.referenceType, m.referenceId)}</td>
                            <td class="mono">${this.esc(m.actorEmail || '—')}</td>
                            <td style="white-space: normal; max-width: 260px;">${this.esc(m.note || '')}</td>
                        </tr>`;
                }).join('');
        } else {
            movementsBody.innerHTML = `<tr><td colspan="7" class="text-center text-muted">${this.esc(movements.reason?.message || 'Could not load movements.')}</td></tr>`;
        }

        if (allocations.status === 'fulfilled') {
            const rows = allocations.value || [];
            allocationsBody.innerHTML = rows.length === 0
                ? '<tr><td colspan="6" class="text-center text-muted">No sales order has consumed this lot yet.</td></tr>'
                : rows.map(a => {
                    const order = this.salesOrders.find(so => so.id === a.salesOrderId);
                    const line = order ? this.orderLines(order).find(l => l.id != null && l.id === a.salesOrderLineId) : null;
                    const qty = parseFloat(a.quantity || 0);
                    const unitCost = parseFloat(a.unitCost || 0);
                    return `
                        <tr>
                            <td class="mono"><strong>${this.esc(a.salesOrderNumber || order?.orderNumber || `#${a.salesOrderId}`)}</strong>${order ? `<small class="line-codes">${this.esc(order.customerCode)}</small>` : ''}</td>
                            <td>${line ? `Line ${this.esc(line.lineNumber)} · <span class="badge badge-info">${this.esc(line.productCode)}</span>` : '<span class="text-muted">—</span>'}</td>
                            <td><strong>${this.fmtQty(qty)} ${this.esc(unit)}</strong></td>
                            <td>₹${unitCost.toFixed(2)}</td>
                            <td>${this.fmtMoney(qty * unitCost)}</td>
                            <td>${this.formatDateTime(a.allocatedAt)}</td>
                        </tr>`;
                }).join('');
        } else {
            allocationsBody.innerHTML = `<tr><td colspan="6" class="text-center text-muted">${this.esc(allocations.reason?.message || 'Could not load allocations.')}</td></tr>`;
        }
    }

    movementBadge(type) {
        const cls = { OPENING_BALANCE: 'badge-info', RECEIVED: 'badge-info', PRODUCED: 'badge-produced', RELEASED: 'badge-success', REJECTED: 'badge-danger', CONSUMED: 'badge-warning' }[type] || 'badge-info';
        return `<span class="badge ${cls}">${this.esc(String(type || '—').replace(/_/g, ' '))}</span>`;
    }

    /** Human-readable reference of a stock movement: resolves PO / sales order / QC ids to their numbers when known. */
    referenceLabel(type, id) {
        if (!type && id == null) return '<span class="text-muted">—</span>';
        const t = String(type || '').toUpperCase();
        const numId = Number(id);
        let label = null;
        if (t.includes('PURCHASE')) {
            label = this.purchaseOrders.find(p => p.id === numId)?.poNumber;
        } else if (t.includes('SALES')) {
            label = this.salesOrders.find(s => s.id === numId)?.orderNumber;
        } else if (t.includes('QC') || t.includes('INSPECTION')) {
            label = this.qcInspections.find(q => q.id === numId)?.inspectionNumber;
        } else if (t.includes('PRODUCTION')) {
            label = this.productionBatches.find(b => b.id === numId)?.batchNumber;
        }
        const main = label || (id != null ? `#${id}` : '—');
        return `<span class="mono">${this.esc(main)}</span>${type ? `<small class="line-codes">${this.esc(String(type).replace(/_/g, ' '))}</small>` : ''}`;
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
            const lines = this.orderLines(so);
            const totalRevenue = parseFloat(so.totalAmount || 0);
            const totalCost = parseFloat(so.totalCost || 0);
            const grossProfit = parseFloat(so.grossProfit || 0);
            const marginPct = parseFloat(so.profitMarginPercentage || 0);
            const unitCostCell = !isDelivered
                ? '<span class="text-muted">—</span>'
                : lines.length === 1
                    ? `₹${parseFloat(lines[0].unitCost ?? so.unitCost ?? 0).toFixed(2)}`
                    : '<span title="Varies by line">varies</span>';

            return `
                <tr>
                    <td class="mono font-bold">${this.esc(so.orderNumber)}</td>
                    <td>${this.esc(so.customerCode)}</td>
                    <td>${this.orderChemicalCell(so)}</td>
                    <td>${this.orderQuantityCell(so)}</td>
                    <td>${this.orderUnitPriceCell(so)}</td>
                    <td class="text-muted">${unitCostCell}</td>
                    <td><strong>${this.fmtMoney(totalRevenue)}</strong></td>
                    <td class="text-muted">${isDelivered ? this.fmtMoney(totalCost) : '<span class="text-muted">—</span>'}</td>
                    <td>
                        ${isDelivered ? `
                            <span class="${grossProfit >= 0 ? 'badge-profit' : 'badge-loss'}">
                                ${grossProfit >= 0 ? '+' : '-'}${this.fmtMoney(Math.abs(grossProfit))}
                            </span>
                        ` : '<span class="badge" style="background: rgba(148, 163, 184, 0.1); color: #94a3b8; border: 1px solid rgba(148, 163, 184, 0.2);">Pending Dispatch</span>'}
                    </td>
                    <td>${isDelivered ? `<strong>${marginPct.toFixed(1)}%</strong>` : '<span class="text-muted">—</span>'}</td>
                    <td>${this.statusCell(so)}</td>
                    <td>
                        <button class="btn btn-outline btn-sm" onclick="app.openOrderCostingModal(${Number(so.id)})">
                            View Tier Details
                        </button>
                    </td>
                </tr>
            `;
        }).join('');
    }

    /** Per-line analyses of a costing response; single-line responses without `lines` keep everything at the top level. */
    costingLines(data) {
        if (!data) return [];
        if (Array.isArray(data.lines) && data.lines.length > 0) return data.lines;
        if (data.productCode != null || Array.isArray(data.tiers)) return [{ ...data, lineNumber: data.lineNumber ?? 1 }];
        return [];
    }

    /** One bullet per cost tier of a line: quantity, source tier, unit cost and the profit it yields. */
    costingTierBullets(line) {
        const sellPrice = parseFloat(line.unitSellPrice || 0);
        const unit = this.esc(line.unit || 'unit');
        return (line.tiers || []).map((t, idx) => {
            const tierQty = this.fmtQty(t.quantity);
            const unitCost = parseFloat(t.totalUnitCost || 0);
            const unitProfit = sellPrice - unitCost;
            const tierProfit = parseFloat(t.totalProfit || 0);
            const tierName = this.esc(t.tierName || `Tier ${idx + 1}`);

            if (tierProfit >= 0) {
                return `<div style="margin-bottom: 4px;">• <strong>${tierQty} ${unit}</strong> from <strong>${tierName}</strong> (Unit Cost: ₹${unitCost.toFixed(2)}) yielding <strong style="color: #34d399;">+${this.fmtMoney(tierProfit)} profit</strong> (+₹${unitProfit.toFixed(2)}/${unit})</div>`;
            }
            return `<div style="margin-bottom: 4px;">• <strong>${tierQty} ${unit}</strong> from <strong>${tierName}</strong> (Unit Cost: ₹${unitCost.toFixed(2)}) resulting in <strong style="color: #f87171;">-${this.fmtMoney(Math.abs(tierProfit))} variance / loss</strong> (-₹${Math.abs(unitProfit).toFixed(2)}/${unit})</div>`;
        }).join('');
    }

    async openOrderCostingModal(salesOrderId) {
        try {
            const data = await this.api(`/costing/sales-orders/${salesOrderId}`);
            if (!data) return;

            const existingOrder = this.salesOrders.find(so => so.id === salesOrderId || so.orderNumber === data.orderNumber);
            const isDelivered = existingOrder && existingOrder.status === 'DELIVERED';
            const lines = this.costingLines(data);
            const multi = lines.length > 1;

            document.getElementById('modalCostingTitle').innerText = `Deal Costing Breakdown — ${data.orderNumber} (${data.customerCode || ''})`;
            document.getElementById('modalCostingRevenue').innerText = this.fmtMoney(data.totalRevenue);
            document.getElementById('modalCostingCogs').innerText = this.fmtMoney(data.totalCogs);

            const unitCostLabel = document.getElementById('modalCostingUnitCostLabel');
            const unitCostEl = document.getElementById('modalCostingUnitCost');
            if (multi) {
                if (unitCostLabel) unitCostLabel.innerText = 'Raw Material + Production';
                unitCostEl.innerText = (data.totalRawMaterialCost != null || data.totalProductionCost != null)
                    ? `${this.fmtMoney(data.totalRawMaterialCost)} + ${this.fmtMoney(data.totalProductionCost)}`
                    : `${lines.length} lines — see below`;
            } else {
                const line = lines[0] || data;
                if (unitCostLabel) unitCostLabel.innerText = 'Blended Unit Cost';
                unitCostEl.innerText = `₹${parseFloat(line.blendedUnitCost ?? data.blendedUnitCost ?? 0).toFixed(2)} / ${line.unit || data.unit || 'unit'}`;
            }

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
                    profitEl.innerText = `+${this.fmtMoney(grossProfit)} (+${marginPct.toFixed(1)}%)`;
                } else {
                    profitEl.style.color = '#f87171';
                    profitEl.innerText = `-${this.fmtMoney(Math.abs(grossProfit))} (${marginPct.toFixed(1)}%)`;
                }
            }

            const storyBox = document.getElementById('modalCostingStoryBox');
            if (storyBox) {
                const netProfitColor = grossProfit >= 0 ? '#34d399' : '#f87171';
                const netProfitSign = grossProfit >= 0 ? '+' : '-';
                const orderNumber = this.esc(data.orderNumber);
                const tierCount = l => (l.tiers || []).length;
                const tierBox = l => tierCount(l) > 0
                    ? `<div style="background: rgba(0,0,0,0.3); padding: 10px 14px; border-radius: 6px; border-left: 3px solid ${parseFloat(l.totalGrossProfit || 0) >= 0 ? '#34d399' : '#f87171'}; margin-bottom: 8px; font-family: 'JetBrains Mono', monospace; font-size: 0.85rem; line-height: 1.6;">${this.costingTierBullets(l)}</div>`
                    : '<div class="text-muted" style="margin-bottom: 8px; font-size: 0.85rem;">No cost tiers calculated for this chemical yet.</div>';

                let body;
                if (lines.length === 0) {
                    body = '<div class="text-muted">No line details available for this order.</div>';
                } else if (!multi) {
                    const l = lines[0];
                    const unit = this.esc(l.unit || 'unit');
                    body = `
                        <div style="margin-bottom: 8px;">
                            Order <strong>${orderNumber}</strong> demand of <strong>${this.fmtQty(l.orderedQuantity)} ${unit}</strong> of <strong>${this.esc(l.productCode)}</strong> @ <strong>₹${parseFloat(l.unitSellPrice || 0).toFixed(2)}/${unit}</strong> (Total Revenue: <strong>${this.fmtMoney(l.totalRevenue ?? data.totalRevenue)}</strong>) ${isDelivered ? 'was dispatched and fulfilled across' : 'will be fulfilled across'} <strong>${tierCount(l)} cost tier${tierCount(l) === 1 ? '' : 's'}</strong>:
                        </div>
                        ${tierBox(l)}`;
                } else {
                    body = `
                        <div style="margin-bottom: 10px;">
                            Order <strong>${orderNumber}</strong> covers <strong>${lines.length} chemicals</strong> (Total Revenue: <strong>${this.fmtMoney(data.totalRevenue)}</strong>) and ${isDelivered ? 'was dispatched and fulfilled' : 'will be fulfilled'} line by line:
                        </div>
                        ${lines.map(l => {
                            const unit = this.esc(l.unit || 'unit');
                            const lineProfit = parseFloat(l.totalGrossProfit || 0);
                            return `
                                <div style="margin-bottom: 4px;">
                                    <strong>Line ${this.esc(l.lineNumber)} · ${this.esc(l.productCode)}</strong>${l.productName ? ` — ${this.esc(l.productName)}` : ''}:
                                    ${this.fmtQty(l.orderedQuantity)} ${unit} @ ₹${parseFloat(l.unitSellPrice || 0).toFixed(2)}/${unit}
                                    (Revenue ${this.fmtMoney(l.totalRevenue)}, COGS ${this.fmtMoney(l.totalCogs)},
                                    <span style="color: ${lineProfit >= 0 ? '#34d399' : '#f87171'};">${lineProfit >= 0 ? '+' : '-'}${this.fmtMoney(Math.abs(lineProfit))}</span>)
                                    across ${tierCount(l)} cost tier${tierCount(l) === 1 ? '' : 's'}${parseFloat(l.shortageQuantity || 0) > 0 ? ` <span class="badge badge-warning">Shortage ${this.fmtQty(l.shortageQuantity)} ${unit}</span>` : ''}:
                                </div>
                                ${tierBox(l)}`;
                        }).join('')}`;
                }

                storyBox.innerHTML = `
                    ${body}
                    <div style="font-size: 0.9rem;">
                        ${isDelivered ? 'Net Realized Gross Profit (Dispatched):' : 'Projected Gross Profit (Pending Dispatch):'} <strong style="color: ${netProfitColor};">${netProfitSign}${this.fmtMoney(Math.abs(grossProfit))} (${marginPct >= 0 ? '+' : ''}${marginPct.toFixed(1)}% margin)</strong>
                    </div>
                `;
            }

            const tbody = document.querySelector('#modalCostingTiersTable tbody');
            if (tbody) {
                const tierRow = (t, line) => {
                    const unitSellPrice = parseFloat(line.unitSellPrice || 0);
                    const unitProfit = unitSellPrice - parseFloat(t.totalUnitCost || 0);
                    const tierRevenue = parseFloat(t.quantity || 0) * unitSellPrice;
                    const tierProfit = parseFloat(t.totalProfit || 0);
                    const margin = tierRevenue > 0 ? (tierProfit / tierRevenue) * 100 : 0;
                    return `
                        <tr>
                            <td><strong>${this.esc(t.tierName)}</strong></td>
                            <td><span class="badge badge-info">${this.esc(t.sourceDescription)}</span></td>
                            <td><strong>${this.fmtQty(t.quantity)} ${this.esc(line.unit || '')}</strong></td>
                            <td>₹${parseFloat(t.totalUnitCost || 0).toFixed(2)}</td>
                            <td>₹${unitSellPrice.toFixed(2)}</td>
                            <td>
                                <strong style="color: ${unitProfit >= 0 ? '#34d399' : '#f87171'}">
                                    ${unitProfit >= 0 ? '+' : '-'}₹${Math.abs(unitProfit).toFixed(2)}
                                </strong>
                            </td>
                            <td>${this.fmtMoney(t.totalCost)}</td>
                            <td>
                                <span class="${tierProfit >= 0 ? 'badge-profit' : 'badge-loss'}">
                                    ${tierProfit >= 0 ? '+' : '-'}${this.fmtMoney(Math.abs(tierProfit))} (${margin.toFixed(1)}%)
                                </span>
                            </td>
                        </tr>
                    `;
                };
                const html = lines.map(line => {
                    const tiers = line.tiers || [];
                    const lineProfit = parseFloat(line.totalGrossProfit || 0);
                    const header = multi ? `
                        <tr class="line-group-row">
                            <td colspan="8">
                                <strong>Line ${this.esc(line.lineNumber)} · ${this.esc(line.productCode)}</strong>${line.productName ? ` — ${this.esc(line.productName)}` : ''}
                                · ${this.fmtQty(line.orderedQuantity)} ${this.esc(line.unit || '')} @ ₹${parseFloat(line.unitSellPrice || 0).toFixed(2)}
                                · Revenue ${this.fmtMoney(line.totalRevenue)} · COGS ${this.fmtMoney(line.totalCogs)}
                                · <span style="color: ${lineProfit >= 0 ? '#34d399' : '#f87171'};">${lineProfit >= 0 ? '+' : '-'}${this.fmtMoney(Math.abs(lineProfit))} (${parseFloat(line.profitMarginPercentage || 0).toFixed(1)}%)</span>
                            </td>
                        </tr>` : '';
                    const rows = tiers.length > 0
                        ? tiers.map(t => tierRow(t, line)).join('')
                        : '<tr><td colspan="8" class="text-center text-muted">No cost tiers for this chemical.</td></tr>';
                    return header + rows;
                }).join('');
                tbody.innerHTML = html || '<tr><td colspan="8" class="text-center text-muted">No tier details available.</td></tr>';
            }

            this.openModal('modalOrderCostingBreakdown');
        } catch (err) {}
    }

    // --- Badges & Formatting ---
    getStatusBadge(status) {
        if (!status) return '—';
        const str = this.esc(status);
        if (['RELEASED', 'APPROVED', 'PASSED', 'COMPLETED', 'DELIVERED', 'DISPATCHED'].includes(str)) {
            return `<span class="badge badge-success">${str}</span>`;
        }
        if (['QUARANTINE', 'PURCHASE_REQUISITION_RAISED', 'PROCESSING'].includes(str)) {
            return `<span class="badge badge-warning">${str}</span>`;
        }
        if (['REJECTED', 'FAILED', 'CANCELLED', 'EXPIRED'].includes(str)) {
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

    // --- Order line editors (sales orders: 'so', purchase orders: 'po') ---
    lineContainer(kind) {
        return document.getElementById(kind === 'so' ? 'soLinesContainer' : 'poLinesContainer');
    }

    lineRows(kind) {
        const container = this.lineContainer(kind);
        return container ? [...container.querySelectorAll('.order-line-row')] : [];
    }

    lineChoice(kind, productId) {
        return (this.lineChoices[kind] || []).find(c => c.id === productId) || null;
    }

    /** Shows a message instead of line rows (e.g. "choose a supplier first") and disables adding lines. */
    showLinesMessage(kind, message) {
        const container = this.lineContainer(kind);
        if (container) {
            container.innerHTML = '';
            const empty = document.createElement('div');
            empty.className = 'order-lines-empty';
            empty.textContent = message;
            container.appendChild(empty);
        }
        const addBtn = document.getElementById(kind === 'so' ? 'btnSoAddLine' : 'btnPoAddLine');
        if (addBtn) addBtn.disabled = true;
        this.updateLineTotals(kind);
    }

    /** Adds a line for `productId`, or for the first chemical not yet on the order. Returns the new row. */
    addOrderLine(kind, productId = null, quantity = null) {
        const container = this.lineContainer(kind);
        if (!container) return null;
        const used = new Set(this.lineRows(kind).map(r => parseInt(r.querySelector('.line-product').value)));
        const choices = this.lineChoices[kind] || [];
        const choice = (productId != null && !used.has(productId) && this.lineChoice(kind, productId))
            || choices.find(c => !used.has(c.id));
        if (!choice) {
            this.showToast('Every available chemical is already on this order.', 'info');
            return null;
        }
        container.querySelector('.order-lines-empty')?.remove();

        const row = document.createElement('div');
        row.className = 'order-line-row';
        // Static markup only; chemical names are added as <option> text below.
        row.innerHTML = `
            <select class="line-product" required aria-label="Chemical"></select>
            <div>
                <input type="number" class="line-qty" min="0.0001" step="any" required aria-label="Quantity">
                <small class="line-hint"></small>
            </div>
            <input type="number" class="line-price" min="0.01" step="0.01" required aria-label="Unit price">
            <div class="line-amount">₹0.00</div>
            <button type="button" class="btn-line-remove" title="Remove this chemical" aria-label="Remove this chemical">&times;</button>`;
        container.appendChild(row);
        this.refreshLineOptions(kind);
        row.querySelector('.line-product').value = String(choice.id);
        this.applyLineDefaults(kind, row);

        const qtyInput = row.querySelector('.line-qty');
        if (quantity != null) {
            qtyInput.value = quantity;
        } else {
            qtyInput.value = choice.max != null ? Math.min(100, parseFloat(choice.max)) : 100;
        }
        this.refreshLineOptions(kind);
        this.updateLineTotals(kind);
        return row;
    }

    removeOrderLine(kind, row) {
        if (!row || this.lineRows(kind).length <= 1) return;
        row.remove();
        this.refreshLineOptions(kind);
        this.updateLineTotals(kind);
    }

    /** Fills the price (and, for purchase orders, the max supply limit) from the chosen chemical. */
    applyLineDefaults(kind, row) {
        const choice = this.lineChoice(kind, parseInt(row.querySelector('.line-product').value));
        const priceInput = row.querySelector('.line-price');
        const qtyInput = row.querySelector('.line-qty');
        if (!choice) return;
        priceInput.value = parseFloat(choice.price || 0).toFixed(2);
        if (choice.max != null) {
            qtyInput.max = choice.max;
        } else {
            qtyInput.removeAttribute('max');
        }
    }

    /** Rebuilds each row's chemical list so a chemical already on another line cannot be chosen twice. */
    refreshLineOptions(kind) {
        const rows = this.lineRows(kind);
        const choices = this.lineChoices[kind] || [];
        const selected = rows.map(r => parseInt(r.querySelector('.line-product').value));
        rows.forEach((row, idx) => {
            const select = row.querySelector('.line-product');
            const current = selected[idx];
            const takenElsewhere = new Set(selected.filter((id, j) => j !== idx && !isNaN(id)));
            select.innerHTML = choices.map(c => `<option value="${Number(c.id)}"${takenElsewhere.has(c.id) ? ' disabled' : ''}>${this.esc(c.label)}${takenElsewhere.has(c.id) ? ' (already on order)' : ''}</option>`).join('');
            if (!isNaN(current)) select.value = String(current);
            row.querySelector('.btn-line-remove').disabled = rows.length <= 1;
        });
        const addBtn = document.getElementById(kind === 'so' ? 'btnSoAddLine' : 'btnPoAddLine');
        if (addBtn) addBtn.disabled = choices.length === 0 || rows.length >= choices.length;
    }

    /** Reads the editor rows as { productId, orderedQuantity, unitPrice } plus the chosen catalog entry. */
    readOrderLines(kind) {
        return this.lineRows(kind).map(row => {
            const productId = parseInt(row.querySelector('.line-product').value);
            return {
                productId,
                orderedQuantity: parseFloat(row.querySelector('.line-qty').value),
                unitPrice: parseFloat(row.querySelector('.line-price').value),
                choice: this.lineChoice(kind, productId)
            };
        });
    }

    /** Checks the lines client-side; returns an error message or null. The server validates again. */
    validateOrderLines(kind, lines) {
        if (lines.length === 0) return 'Add at least one chemical to the order.';
        const seen = new Set();
        for (const l of lines) {
            const name = l.choice ? l.choice.code : 'a line';
            if (isNaN(l.productId) || !l.choice) return 'Please choose a chemical on every line.';
            if (seen.has(l.productId)) return `${name} is on the order twice. Each chemical can appear only once.`;
            seen.add(l.productId);
            if (isNaN(l.orderedQuantity) || l.orderedQuantity <= 0) return `Enter a quantity greater than zero for ${name}.`;
            if (isNaN(l.unitPrice) || l.unitPrice <= 0) return `Enter a unit price greater than zero for ${name}.`;
            if (l.choice.max != null && l.orderedQuantity > parseFloat(l.choice.max)) {
                return `${name}: this supplier can supply at most ${this.fmtQty(l.choice.max)} ${l.choice.unit} per order.`;
            }
        }
        return null;
    }

    updateLineTotals(kind) {
        if (kind === 'so') this.updateSalesFinancials();
        else this.updatePoTotals();
    }

    /** Per-line amounts and hints shared by both editors; returns the order total. */
    updateLineAmounts(kind) {
        let total = 0;
        this.lineRows(kind).forEach(row => {
            const qty = parseFloat(row.querySelector('.line-qty').value || 0);
            const price = parseFloat(row.querySelector('.line-price').value || 0);
            const amount = (isNaN(qty) ? 0 : qty) * (isNaN(price) ? 0 : price);
            total += amount;
            row.querySelector('.line-amount').innerText = this.fmtMoney(amount);

            const choice = this.lineChoice(kind, parseInt(row.querySelector('.line-product').value));
            const hint = row.querySelector('.line-hint');
            if (!choice) {
                hint.innerText = '';
            } else if (choice.max != null) {
                const over = qty > parseFloat(choice.max);
                hint.classList.toggle('is-error', over);
                hint.innerText = `${over ? 'Exceeds max' : 'Max'} ${this.fmtQty(choice.max)} ${choice.unit}`;
            } else {
                hint.classList.remove('is-error');
                hint.innerText = choice.unit || '';
            }
        });
        return total;
    }

    /** Live order total plus projected COGS / profit across every line of the sales order. */
    updateSalesFinancials() {
        const revenue = this.updateLineAmounts('so');
        let matCostTotal = 0;
        let prodCostTotal = 0;
        this.readOrderLines('so').forEach(l => {
            const product = this.products.find(p => p.id === l.productId);
            const q = isNaN(l.orderedQuantity) ? 0 : l.orderedQuantity;
            const rawMatCost = product ? parseFloat(product.rawMaterialCost || 0) : 0;
            const prodCost = product ? parseFloat(product.productionCost || 0) : 0;
            const stdCost = product ? parseFloat(product.standardCost || (rawMatCost + prodCost)) : 0;
            matCostTotal += q * (rawMatCost > 0 ? rawMatCost : stdCost);
            prodCostTotal += q * prodCost;
        });
        const totalCogs = matCostTotal + prodCostTotal;
        const profit = revenue - totalCogs;
        const margin = revenue > 0 ? ((profit / revenue) * 100).toFixed(1) : '0.0';

        const set = (id, text) => { const el = document.getElementById(id); if (el) el.innerText = text; };
        set('soOrderTotal', this.fmtMoney(revenue));
        set('soCalculatedRevenue', this.fmtMoney(revenue));
        set('soCalculatedMatCost', this.fmtMoney(matCostTotal));
        set('soCalculatedProdCost', this.fmtMoney(prodCostTotal));
        set('soCalculatedCost', this.fmtMoney(totalCogs));

        const profitEl = document.getElementById('soCalculatedProfit');
        if (profitEl) {
            if (profit > 0) {
                profitEl.style.color = '#34d399';
                profitEl.innerText = `+${this.fmtMoney(profit)} (+${margin}% margin)`;
            } else if (profit < 0) {
                profitEl.style.color = '#f87171';
                profitEl.innerText = `-${this.fmtMoney(Math.abs(profit))} (${margin}% loss)`;
            } else {
                profitEl.style.color = '#94a3b8';
                profitEl.innerText = `₹0.00 (0.0% break-even)`;
            }
        }
    }

    updatePoTotals() {
        const total = this.updateLineAmounts('po');
        const el = document.getElementById('poOrderTotal');
        if (el) el.innerText = this.fmtMoney(total);
    }

    /** Opens the sales order form with one line (for `productId` when given). */
    openSalesModal(productId = null) {
        const custSelect = document.getElementById('soCustomerId');

        // Inactive customers and products cannot be used for new orders (the server rejects them).
        const customers = this.customers.filter(c => this.isActiveRecord(c));
        // Raw materials are bought and used in recipes, never sold.
        const products = this.products.filter(p => this.isActiveRecord(p) && this.isSellable(p));
        if (custSelect) {
            custSelect.innerHTML = customers.length > 0 
                ? customers.map(c => `<option value="${Number(c.id)}">${this.esc(c.customerCode)} — ${this.esc(c.name)}</option>`).join('')
                : '<option disabled>No active customers. Add or reactivate a customer first.</option>';
        }

        this.lineChoices.so = products.map(p => ({
            id: Number(p.id),
            code: p.code,
            unit: p.unitOfMeasure,
            price: parseFloat(p.benchmarkSellingPrice || p.standardCost || 18.00),
            max: null,
            label: `${p.code} — ${p.name} (₹${parseFloat(p.benchmarkSellingPrice || p.standardCost || 0).toFixed(2)}/${p.unitOfMeasure})`
        }));
        if (products.length === 0) {
            this.showLinesMessage('so', 'No active products. Add or reactivate a chemical product first.');
        } else {
            this.lineContainer('so').innerHTML = '';
            this.addOrderLine('so', productId != null ? Number(productId) : null);
        }

        this.openModal('modalSalesOrder');
        this.updateSalesFinancials();
    }

    openSalesModalWithProduct(productId) {
        this.openSalesModal(productId);
    }

    /** Purchase order form: choose the supplier first, then add lines from that supplier's catalog. */
    openPoModal() {
        this.poShortage = null;
        this.poOffers = [];
        this.lineChoices.po = [];
        this.poCatalogRequest++;

        const banner = document.getElementById('poShortageBanner');
        if (banner) { banner.style.display = 'none'; banner.textContent = ''; }
        const label = document.getElementById('poSupplierLabel');
        if (label) label.innerHTML = 'Raw Material Supplier <span class="required">*</span>';
        const hint = document.getElementById('poOfferHint');
        if (hint) hint.innerText = '';
        const notesInput = document.getElementById('poNotes');
        if (notesInput) notesInput.value = '';

        const suppSelect = document.getElementById('poSupplierId');
        const suppliers = this.suppliers.filter(s => this.isActiveRecord(s));
        if (suppSelect) {
            suppSelect.innerHTML = suppliers.length > 0
                ? '<option value="" selected disabled>Select a supplier…</option>' +
                  suppliers.map(s => `<option value="${Number(s.id)}">${this.esc(s.supplierCode)} — ${this.esc(s.name)}</option>`).join('')
                : '<option value="" selected disabled>No active suppliers registered.</option>';
        }
        this.showLinesMessage('po', 'Choose a supplier first to list the chemicals it supplies.');
        this.openModal('modalPurchaseOrder');
    }

    /** Loads the chosen supplier's catalog and starts the PO with one line (the shortage chemical in shortage mode). */
    async onPoSupplierChange() {
        const supplierId = parseInt(document.getElementById('poSupplierId')?.value);
        const hint = document.getElementById('poOfferHint');
        this.lineChoices.po = [];
        if (isNaN(supplierId)) {
            this.showLinesMessage('po', 'Choose a supplier first to list the chemicals it supplies.');
            return;
        }
        const request = ++this.poCatalogRequest;
        this.showLinesMessage('po', 'Loading this supplier\'s catalog...');

        let entries = [];
        try {
            entries = await this.api(`/suppliers/${supplierId}/products`) || [];
        } catch (err) {
            entries = [];
        }
        if (request !== this.poCatalogRequest) return; // a newer supplier was chosen meanwhile

        this.lineChoices.po = entries.map(e => ({
            id: Number(e.productId),
            code: e.productCode,
            unit: e.unit,
            price: parseFloat(e.unitPrice || 0),
            max: e.maxSupplyQuantity != null ? parseFloat(e.maxSupplyQuantity) : null,
            label: `${e.productCode} — ${e.productName} (₹${parseFloat(e.unitPrice || 0).toFixed(2)}/${e.unit}, max ${parseFloat(e.maxSupplyQuantity)} ${e.unit})`
        }));
        if (this.lineChoices.po.length === 0) {
            if (hint) hint.innerText = '';
            this.showLinesMessage('po', 'This supplier has no chemicals in its catalog yet. Add them via Partners → Catalog.');
            return;
        }

        this.lineContainer('po').innerHTML = '';
        const shortage = this.poShortage;
        if (shortage && this.lineChoice('po', shortage.productId)) {
            this.addOrderLine('po', shortage.productId, shortage.quantity);
            const offer = this.poOffers.find(o => o.supplierId === supplierId);
            if (hint) hint.innerText = offer
                ? `Catalog price ₹${parseFloat(offer.unitPrice).toFixed(2)}/${offer.unit}; this supplier can supply at most ${parseFloat(offer.maxSupplyQuantity)} ${offer.unit} per order.`
                : '';
        } else {
            this.addOrderLine('po');
            if (hint) hint.innerText = `${this.lineChoices.po.length} chemical${this.lineChoices.po.length === 1 ? '' : 's'} in this supplier's catalog.`;
        }
    }

    /** MRP "+ Issue PO" button: opens the PO form for that requirement's shortage. */
    issuePoForRequirement(requirementId) {
        const m = this.materialRequirements.find(r => r.id === requirementId);
        if (!m) return;
        this.openPoModalWithShortage(m.productCode, m.shortageQuantity, m.requirementNumber, m.salesOrderNumber);
    }

    /** Shortage shortcut: lists the suppliers offering that chemical (cheapest first) and prefills a one-line PO. */
    async openPoModalWithShortage(productCode, shortageQuantity, requirementNumber, salesOrderNumber) {
        const prod = this.products.find(p => p.code === productCode);
        if (!prod) {
            this.showToast(`Chemical ${productCode} is not in the product catalog.`, 'error');
            return;
        }
        this.openPoModal();
        const quantity = parseFloat(shortageQuantity || 0) > 0 ? parseFloat(shortageQuantity) : null;
        this.poShortage = { productId: Number(prod.id), productCode: prod.code, quantity };

        const banner = document.getElementById('poShortageBanner');
        if (banner) {
            banner.textContent = `Sourcing shortage of ${quantity != null ? this.fmtQty(quantity) + ' ' + (prod.unitOfMeasure || '') : ''} ${prod.code} — ${prod.name}` +
                `${requirementNumber ? ` for requirement ${requirementNumber}` : ''}${salesOrderNumber ? ` (${salesOrderNumber})` : ''}.`;
            banner.style.display = '';
        }
        const label = document.getElementById('poSupplierLabel');
        if (label) label.innerHTML = `Raw Material Supplier <span class="required">*</span> <span class="text-muted">(only suppliers of ${this.esc(prod.code)}, cheapest first)</span>`;
        const notesInput = document.getElementById('poNotes');
        if (notesInput) notesInput.value = `Fulfills requirement ${requirementNumber || ''} (${salesOrderNumber || ''})`;

        const suppSelect = document.getElementById('poSupplierId');
        if (suppSelect) suppSelect.innerHTML = '<option value="" selected disabled>Loading suppliers...</option>';
        const request = ++this.poCatalogRequest;
        let offers = [];
        try {
            offers = await this.api(`/suppliers/offers?productId=${Number(prod.id)}`) || [];
        } catch (err) {
            offers = [];
        }
        if (request !== this.poCatalogRequest) return;
        this.poOffers = offers;

        if (!suppSelect) return;
        if (offers.length === 0) {
            suppSelect.innerHTML = '<option value="" selected disabled>No supplier supplies this chemical. Add it to a supplier\'s catalog first.</option>';
            this.showLinesMessage('po', `No supplier has ${prod.code} in its catalog.`);
            return;
        }
        suppSelect.innerHTML = offers.map(o => `<option value="${Number(o.supplierId)}">${this.esc(o.supplierCode)} — ${this.esc(o.supplierName)} (₹${parseFloat(o.unitPrice).toFixed(2)}, max ${parseFloat(o.maxSupplyQuantity)} ${this.esc(o.unit)}${o.distanceKm != null ? ', ' + parseFloat(o.distanceKm) + ' km' : ''})</option>`).join('');
        suppSelect.value = String(Number(offers[0].supplierId));
        await this.onPoSupplierChange();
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
    // --- Product / customer / supplier: create and edit share one modal each ---
    openEntityModal(kind, id = null) {
        const cfg = ENTITY_FORMS[kind];
        const record = id == null ? null : this[cfg.list].find(r => r.id === id);
        if (id != null && !record) return;

        document.getElementById(cfg.form).reset();
        this.editingIds[kind] = record ? record.id : null;

        document.getElementById(cfg.title).innerText = record ? `${cfg.editTitle} — ${record[cfg.codeField]}` : cfg.createTitle;
        document.getElementById(cfg.submit).innerText = record ? 'Save Changes' : cfg.createSubmit;
        cfg.locked.forEach(fieldId => {
            const el = document.getElementById(fieldId);
            if (!el) return;
            if (el.tagName === 'SELECT') el.disabled = !!record;
            else el.readOnly = !!record;
            el.title = record ? 'Cannot be changed after creation' : '';
        });
        document.getElementById(cfg.activeGroup).style.display = record ? '' : 'none';
        document.getElementById(cfg.active).checked = record ? this.isActiveRecord(record) : true;

        if (record) {
            Object.entries(cfg.fill(record)).forEach(([fieldId, value]) => {
                const el = document.getElementById(fieldId);
                if (el) el.value = value ?? '';
            });
        }
        this.openModal(cfg.modal);
    }

    /** POSTs a new record or PUTs the one being edited, then refreshes the console. */
    async saveEntity(kind, createPayload, updatePayload, describe) {
        const cfg = ENTITY_FORMS[kind];
        const id = this.editingIds[kind];
        const isEdit = id != null;
        try {
            const res = isEdit
                ? await this.api(`${cfg.endpoint}/${id}`, { method: 'PUT', body: JSON.stringify(updatePayload) })
                : await this.api(cfg.endpoint, { method: 'POST', body: JSON.stringify(createPayload) });
            const label = describe(res);
            this.showToast(`${label} ${isEdit ? 'updated' : 'created'}!`, 'success');
            this.logActivity(isEdit
                ? `Updated ${label}${this.isActiveRecord(res) ? '' : ' (inactive)'}`
                : `Registered ${label}`, isEdit ? 'info' : 'success');
            this.closeModal(cfg.modal);
            document.getElementById(cfg.form).reset();
            this.editingIds[kind] = null;
            await this.loadAllData();
        } catch (err) {}
    }

    editingRecord(kind) {
        const id = this.editingIds[kind];
        return id == null ? null : this[ENTITY_FORMS[kind].list].find(r => r.id === id) || null;
    }

    async handleProductSubmit(e) {
        e.preventDefault();
        const rawMat = parseFloat(document.getElementById('prodRawMatCost')?.value || 0);
        const prodCost = parseFloat(document.getElementById('prodProdCost')?.value || 0);
        const benchmark = parseFloat(document.getElementById('prodBenchmarkPrice')?.value || 0);
        const existing = this.editingRecord('product');

        const fields = {
            name: document.getElementById('prodName').value.trim(),
            rawMaterialCost: rawMat,
            productionCost: prodCost,
            standardCost: rawMat + prodCost,
            benchmarkSellingPrice: benchmark,
            rawMaterialsDescription: document.getElementById('prodRawMaterialsDesc')?.value?.trim() || '',
            gstRate: parseFloat(document.getElementById('prodGstRate').value),
            productType: document.getElementById('prodType').value || 'BOTH'
        };
        const hsnCode = document.getElementById('prodHsnCode').value.trim();
        if (hsnCode && !/^[0-9]{4,8}$/.test(hsnCode)) {
            this.showToast('HSN code must be 4 to 8 digits.', 'error');
            return;
        }
        // Blank = no HSN on create; on edit, omitting it keeps the current code.
        if (hsnCode) fields.hsnCode = hsnCode;
        await this.saveEntity('product',
            {
                code: document.getElementById('prodCode').value.trim(),
                unitOfMeasure: document.getElementById('prodUom').value,
                ...fields
            },
            {
                ...fields,
                // Not editable in this form: send back the current value so it is kept.
                safetyStockQuantity: existing?.safetyStockQuantity,
                active: document.getElementById('prodActive').checked
            },
            res => `chemical ${res.code} (${res.name})`);
    }

    async handleCustomerSubmit(e) {
        e.preventDefault();
        const existing = this.editingRecord('customer');
        const fields = {
            name: document.getElementById('custName').value.trim(),
            gstNumber: document.getElementById('custGst') ? document.getElementById('custGst').value.trim().toUpperCase() : null,
            email: document.getElementById('custEmail').value.trim(),
            address: document.getElementById('custAddress').value.trim(),
            // Blank = take the state from the GSTIN's first two digits
            stateCode: document.getElementById('custStateCode').value || null
        };
        await this.saveEntity('customer',
            { customerCode: document.getElementById('custCode').value.trim(), ...fields },
            { ...fields, phone: existing?.phone, active: document.getElementById('custActive').checked },
            res => `customer ${res.customerCode} (${res.name})`);
    }

    async handleSupplierSubmit(e) {
        e.preventDefault();
        const existing = this.editingRecord('supplier');
        const distance = document.getElementById('suppDistanceKm')?.value;
        const fields = {
            name: document.getElementById('suppName').value.trim(),
            email: document.getElementById('suppEmail').value.trim(),
            address: document.getElementById('suppAddress') ? document.getElementById('suppAddress').value.trim() : null,
            distanceKm: distance !== undefined && distance !== '' ? parseFloat(distance) : null
        };
        await this.saveEntity('supplier',
            { supplierCode: document.getElementById('suppCode').value.trim(), ...fields },
            { ...fields, phone: existing?.phone, active: document.getElementById('suppActive').checked },
            res => `supplier ${res.supplierCode} (${res.name})`);
    }

    // --- Cancel a sales order (CONFIRMED) or purchase order (SENT or ACCEPTED, i.e. not yet shipped) with a reason ---
    openCancelOrderModal(kind, id) {
        if (kind === 'invoice') {
            this.openCancelInvoiceModal(id);
            return;
        }
        if (kind === 'batch') {
            this.openCancelBatchModal(id);
            return;
        }
        this.setCancelModalLabels('Keep Order', 'Cancel Order', 'e.g. Customer withdrew the order');
        const isSales = kind === 'sales';
        const order = (isSales ? this.salesOrders : this.purchaseOrders).find(o => o.id === id);
        if (!order) return;
        this.cancelTarget = { kind, id };

        const number = isSales ? order.orderNumber : order.poNumber;
        const items = this.orderSummaryText(order);
        document.getElementById('cancelOrderTitle').innerText = isSales
            ? `Cancel Sales Order ${number}`
            : `Cancel Purchase Order ${number}`;
        document.getElementById('cancelOrderDescription').innerText = isSales
            ? `The order from ${order.customerCode} for ${items} will be cancelled and will not be dispatched. This cannot be undone.`
            : `The purchase of ${items} from ${order.supplierCode} will be cancelled and can no longer be received. This cannot be undone.`;
        document.getElementById('formCancelOrder').reset();
        document.getElementById('cancelReasonCount').innerText = '0';
        this.openModal('modalCancelOrder');
        document.getElementById('cancelReason').focus();
    }

    async handleCancelOrderSubmit(e) {
        e.preventDefault();
        if (!this.cancelTarget) return;
        const reason = document.getElementById('cancelReason').value.trim();
        if (!reason) {
            this.showToast('Please enter a reason for the cancellation.', 'error');
            return;
        }
        if (reason.length > 500) {
            this.showToast('The reason can be at most 500 characters.', 'error');
            return;
        }

        const { kind, id } = this.cancelTarget;
        const btn = document.getElementById('btnCancelOrderSubmit');
        if (kind === 'batch') {
            if (btn) btn.disabled = true;
            try {
                const res = await this.api(`/production-batches/${Number(id)}/cancel`, { method: 'POST', body: JSON.stringify({ reason }) });
                this.showToast(`Production batch ${res.batchNumber} cancelled.`, 'success');
                this.logActivity(`Cancelled production batch ${res.batchNumber}: ${res.cancellationReason || reason}`, 'warning');
                this.closeModal('modalCancelOrder');
                this.cancelTarget = null;
                await this.afterBatchAction(res);
            } catch (err) {
            } finally {
                if (btn) btn.disabled = false;
            }
            return;
        }
        if (kind === 'invoice') {
            if (btn) btn.disabled = true;
            try {
                const res = await this.api(`/invoices/${Number(id)}/cancel`, { method: 'POST', body: JSON.stringify({ reason }) });
                this.showToast(`Invoice ${res.invoiceNumber} cancelled.`, 'success');
                this.logActivity(`Cancelled invoice ${res.invoiceNumber}: ${res.cancellationReason || reason}`, 'warning');
                this.closeModal('modalCancelOrder');
                this.cancelTarget = null;
                this.refreshInvoiceView(res);
                await this.loadAllData();
            } catch (err) {
            } finally {
                if (btn) btn.disabled = false;
            }
            return;
        }
        const endpoint = kind === 'sales' ? `/sales-orders/${id}/cancel` : `/purchase-orders/${id}/cancel`;
        if (btn) btn.disabled = true;
        try {
            const res = await this.api(endpoint, { method: 'POST', body: JSON.stringify({ reason }) });
            const number = kind === 'sales' ? res.orderNumber : res.poNumber;
            this.showToast(`${kind === 'sales' ? 'Sales order' : 'Purchase order'} ${number} cancelled.`, 'success');
            this.logActivity(`Cancelled ${kind === 'sales' ? 'sales order' : 'purchase order'} ${number}: ${res.cancellationReason || reason}`, 'warning');
            this.closeModal('modalCancelOrder');
            this.cancelTarget = null;
            await this.loadAllData();
        } catch (err) {
        } finally {
            if (btn) btn.disabled = false;
        }
    }

    // --- Administration: users and audit log (admin only; the server enforces this too) ---
    async loadAdminData() {
        if (!this.isAdmin()) return;
        await Promise.allSettled([this.loadAdminUsers(), this.loadAuditLog(0)]);
    }

    async loadAdminUsers() {
        if (!this.isAdmin()) return;
        const tbody = document.querySelector('#adminUsersTable tbody');
        try {
            this.adminUsers = await this.api('/admin/users') || [];
        } catch (err) {
            if (tbody) tbody.innerHTML = `<tr><td colspan="7" class="text-center text-muted">${this.esc(err.message)}</td></tr>`;
            return;
        }
        this.renderAdminUsers();
    }

    isOwnAccount(user) {
        const me = this.getCurrentUser() || {};
        if (me.userId != null && user.id === me.userId) return true;
        return !!(user.email && me.email && user.email.toLowerCase() === me.email.toLowerCase());
    }

    renderAdminUsers() {
        const tbody = document.querySelector('#adminUsersTable tbody');
        if (!tbody) return;
        if (this.adminUsers.length === 0) {
            tbody.innerHTML = '<tr><td colspan="7" class="text-center text-muted">No user accounts found.</td></tr>';
            return;
        }
        tbody.innerHTML = this.adminUsers.map(u => {
            const id = Number(u.id);
            const self = this.isOwnAccount(u);
            const statusBadge = u.active
                ? '<span class="badge badge-success">Active</span>'
                : '<span class="badge badge-danger">Inactive</span>';
            const verifiedBadge = u.emailVerified === false ? ' <span class="badge badge-warning">Unverified</span>' : '';
            const lockedCell = u.locked
                ? `<span class="badge badge-warning">Locked</span><br>${this.formatDateTime(u.lockedUntil)}`
                : '<span class="text-muted">—</span>';
            const toggleBtn = u.active
                ? `<button class="btn btn-outline btn-sm" onclick="app.setUserActive(${id}, false)" ${self ? 'disabled title="You cannot deactivate your own account"' : ''}>Deactivate</button>`
                : `<button class="btn btn-outline btn-sm" onclick="app.setUserActive(${id}, true)">Activate</button>`;
            return `
                <tr>
                    <td class="mono">${this.esc(u.email)}${self ? ' <span class="badge badge-info">You</span>' : ''}</td>
                    <td>${this.esc(u.fullName || '—')}</td>
                    <td><span class="badge badge-info">${this.esc(u.role)}</span></td>
                    <td>${this.esc(u.companyName || '—')}</td>
                    <td>${statusBadge}${verifiedBadge}</td>
                    <td>${lockedCell}</td>
                    <td>
                        <div style="display: flex; gap: 6px; flex-wrap: wrap;">
                            ${toggleBtn}
                            ${u.locked ? `<button class="btn btn-outline btn-sm" onclick="app.unlockUser(${id})">Unlock</button>` : ''}
                            <button class="btn btn-outline btn-sm" onclick="app.openAdminResetPassword(${id})">Reset Password</button>
                        </div>
                    </td>
                </tr>
            `;
        }).join('');
    }

    replaceAdminUser(updated) {
        if (!updated) return;
        const idx = this.adminUsers.findIndex(u => u.id === updated.id);
        if (idx >= 0) this.adminUsers[idx] = updated;
        this.renderAdminUsers();
    }

    async setUserActive(userId, active) {
        try {
            const res = await this.api(`/admin/users/${userId}/status`, { method: 'PATCH', body: JSON.stringify({ active }) });
            this.showToast(`${res.email} ${active ? 'activated' : 'deactivated'}.`, 'success');
            this.logActivity(`User ${res.email} ${active ? 'activated' : 'deactivated'}`, active ? 'info' : 'warning');
            this.replaceAdminUser(res);
        } catch (err) {}
    }

    async unlockUser(userId) {
        try {
            const res = await this.api(`/admin/users/${userId}/unlock`, { method: 'POST' });
            this.showToast(`${res.email} unlocked.`, 'success');
            this.logActivity(`Cleared sign-in lockout for ${res.email}`, 'info');
            this.replaceAdminUser(res);
        } catch (err) {}
    }

    openAdminResetPassword(userId) {
        const user = this.adminUsers.find(u => u.id === userId);
        if (!user) return;
        this.resetPasswordUserId = user.id;
        document.getElementById('formAdminResetPassword').reset();
        document.getElementById('adminResetUserEmail').innerText = user.email;
        this.showAdminResetError(null);
        this.openModal('modalAdminResetPassword');
        document.getElementById('adminResetNewPassword').focus();
    }

    showAdminResetError(message) {
        const el = document.getElementById('adminResetError');
        if (!el) return;
        el.innerText = message || '';
        el.style.display = message ? 'block' : 'none';
    }

    async handleAdminResetPasswordSubmit(e) {
        e.preventDefault();
        const newPassword = document.getElementById('adminResetNewPassword').value;
        const confirmPassword = document.getElementById('adminResetConfirmPassword').value;
        const weak = Account.validatePassword(newPassword);
        if (weak) {
            this.showAdminResetError(weak);
            return;
        }
        if (newPassword !== confirmPassword) {
            this.showAdminResetError('The passwords do not match.');
            return;
        }
        this.showAdminResetError(null);
        try {
            const res = await this.api(`/admin/users/${this.resetPasswordUserId}/reset-password`, {
                method: 'POST',
                body: JSON.stringify({ newPassword })
            });
            this.showToast(`Password reset for ${res.email}.`, 'success');
            this.logActivity(`Administrator reset the password of ${res.email}`, 'warning');
            this.closeModal('modalAdminResetPassword');
            this.resetPasswordUserId = null;
            this.replaceAdminUser(res);
        } catch (err) {
            this.showAdminResetError(err.message);
        }
    }

    readAuditFilters() {
        return {
            action: document.getElementById('auditFilterAction')?.value.trim() || '',
            entityType: document.getElementById('auditFilterEntityType')?.value.trim() || '',
            actor: document.getElementById('auditFilterActor')?.value.trim() || ''
        };
    }

    async loadAuditLog(page = 0) {
        if (!this.isAdmin()) return;
        const params = new URLSearchParams({ page: String(Math.max(0, page)), size: String(this.audit.size) });
        Object.entries(this.readAuditFilters()).forEach(([key, value]) => {
            if (value) params.set(key, value);
        });
        const tbody = document.querySelector('#auditLogTable tbody');
        try {
            const data = await this.api(`/admin/audit-log?${params}`) || {};
            this.audit.page = data.page ?? Math.max(0, page);
            this.audit.totalPages = data.totalPages ?? 0;
            this.audit.totalElements = data.totalElements ?? 0;
            this.renderAuditLog(data.content || []);
        } catch (err) {
            if (tbody) tbody.innerHTML = `<tr><td colspan="8" class="text-center text-muted">${this.esc(err.message)}</td></tr>`;
        }
    }

    renderAuditLog(entries) {
        const tbody = document.querySelector('#auditLogTable tbody');
        if (tbody) {
            tbody.innerHTML = entries.length === 0
                ? '<tr><td colspan="8" class="text-center text-muted">No audit entries match the filters.</td></tr>'
                : entries.map(a => `
                    <tr>
                        <td>${this.formatDateTime(a.occurredAt)}</td>
                        <td class="mono">${this.esc(a.actorEmail || '—')}</td>
                        <td>${a.actorRole ? `<span class="badge badge-info">${this.esc(a.actorRole)}</span>` : '<span class="text-muted">—</span>'}</td>
                        <td><strong class="mono">${this.esc(a.action)}</strong></td>
                        <td>${this.esc(a.entityType || '—')}</td>
                        <td class="mono">${this.esc(a.entityId ?? '—')}</td>
                        <td style="white-space: normal; max-width: 360px;">${this.esc(a.details || '')}</td>
                        <td class="mono">${this.esc(a.ipAddress || '—')}</td>
                    </tr>
                `).join('');
        }

        const { page, totalPages, totalElements } = this.audit;
        const info = document.getElementById('auditPageInfo');
        if (info) {
            info.innerText = totalElements === 0
                ? 'No entries'
                : `Page ${page + 1} of ${Math.max(totalPages, 1)} · ${totalElements.toLocaleString('en-IN')} entries`;
        }
        const prev = document.getElementById('btnAuditPrev');
        const next = document.getElementById('btnAuditNext');
        if (prev) prev.disabled = page <= 0;
        if (next) next.disabled = page + 1 >= totalPages;
    }

    // --- Supplier catalog: chemicals a supplier can supply, price and max supply per order ---
    async openSupplierCatalog(supplierId) {
        const supplier = this.suppliers.find(s => s.id === supplierId);
        if (!supplier) return;
        document.getElementById('formSupplierCatalog').reset();
        document.getElementById('catalogSupplierId').value = supplier.id;
        document.getElementById('supplierCatalogTitle').innerText = `Catalog — ${supplier.name} (${supplier.supplierCode})`;
        // Finished products are made in the factory, never bought from a supplier.
        document.getElementById('catalogProductId').innerHTML = this.products
            .filter(p => p.productType !== 'FINISHED')
            .map(p => `<option value="${Number(p.id)}">${this.esc(p.code)} — ${this.esc(p.name)} (${this.esc(p.unitOfMeasure)})</option>`).join('');
        this.openModal('modalSupplierCatalog');
        await this.renderSupplierCatalog(supplier.id);
    }

    async renderSupplierCatalog(supplierId) {
        const tbody = document.querySelector('#supplierCatalogTable tbody');
        try {
            const entries = await this.api(`/suppliers/${supplierId}/products`) || [];
            const esc = v => String(v ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
            tbody.innerHTML = entries.length === 0
                ? '<tr><td colspan="4" class="text-center text-muted">This supplier has no chemicals yet. It will not be used for sourcing.</td></tr>'
                : entries.map(e => `
                    <tr>
                        <td><strong class="mono">${esc(e.productCode)}</strong> — ${esc(e.productName)}</td>
                        <td class="mono">₹${parseFloat(e.unitPrice).toFixed(2)} / ${esc(e.unit)}</td>
                        <td class="mono">${parseFloat(e.maxSupplyQuantity)} ${esc(e.unit)}</td>
                        <td style="white-space: nowrap;">
                            <button class="btn btn-outline btn-sm" onclick="app.editSupplierCatalogEntry(${Number(e.productId)}, ${Number(e.unitPrice)}, ${Number(e.maxSupplyQuantity)})">Edit</button>
                            <button class="btn btn-outline btn-sm" onclick="app.removeSupplierCatalogEntry(${Number(supplierId)}, ${Number(e.productId)})">Remove</button>
                        </td>
                    </tr>`).join('');
        } catch (err) {
            tbody.innerHTML = '<tr><td colspan="4" class="text-center text-muted">Could not load catalog.</td></tr>';
        }
    }

    editSupplierCatalogEntry(productId, unitPrice, maxSupplyQuantity) {
        document.getElementById('catalogProductId').value = productId;
        document.getElementById('catalogUnitPrice').value = unitPrice;
        document.getElementById('catalogMaxQuantity').value = maxSupplyQuantity;
    }

    async handleSupplierCatalogSubmit(e) {
        e.preventDefault();
        const supplierId = parseInt(document.getElementById('catalogSupplierId').value);
        const productId = parseInt(document.getElementById('catalogProductId').value);
        const payload = {
            unitPrice: parseFloat(document.getElementById('catalogUnitPrice').value),
            maxSupplyQuantity: parseFloat(document.getElementById('catalogMaxQuantity').value)
        };
        try {
            const res = await this.api(`/suppliers/${supplierId}/products/${productId}`, { method: 'PUT', body: JSON.stringify(payload) });
            this.showToast(`${res.supplierCode} supplies ${res.productCode} at ₹${parseFloat(res.unitPrice).toFixed(2)}, max ${parseFloat(res.maxSupplyQuantity)} ${res.unit}`, 'success');
            this.logActivity(`Supplier catalog updated: ${res.supplierCode} → ${res.productCode}`, 'info');
            document.getElementById('formSupplierCatalog').reset();
            await this.renderSupplierCatalog(supplierId);
        } catch (err) {}
    }

    async removeSupplierCatalogEntry(supplierId, productId) {
        try {
            await this.api(`/suppliers/${supplierId}/products/${productId}`, { method: 'DELETE' });
            this.showToast('Chemical removed from supplier catalog', 'success');
            await this.renderSupplierCatalog(supplierId);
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
        if (isNaN(customerId)) {
            this.showToast('Please select a valid customer.', 'error');
            return;
        }
        const lines = this.readOrderLines('so');
        const error = this.validateOrderLines('so', lines);
        if (error) {
            this.showToast(error, 'error');
            return;
        }

        const payload = {
            customerId,
            lines: lines.map(l => ({ productId: l.productId, orderedQuantity: l.orderedQuantity, unitPrice: l.unitPrice }))
        };

        try {
            const res = await this.api('/sales-orders', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Sales Order ${res.orderNumber} confirmed: ${this.orderSummaryText(res)}, total ${this.fmtMoney(res.totalAmount)}.`, 'success');
            if (res.procurementMessage) {
                const uncovered = res.procurementMessage.includes('NOT COVERED') || res.procurementMessage.includes('No supplier');
                this.showToast(res.procurementMessage, uncovered ? 'warning' : 'info');
                this.logActivity(`Auto-sourcing for ${res.orderNumber}: ${res.procurementMessage}`, uncovered ? 'warning' : 'info');
            }
            if (Array.isArray(res.autoPurchaseOrderNumbers) && res.autoPurchaseOrderNumbers.length > 0) {
                this.logActivity(`Automatic purchase orders for ${res.orderNumber}: ${res.autoPurchaseOrderNumbers.join(', ')}`, 'info');
            }
            if (Array.isArray(res.productionBatchNumbers) && res.productionBatchNumbers.length > 0) {
                const batches = res.productionBatchNumbers.join(', ');
                this.showToast(`Production planned for ${res.orderNumber}: ${batches}`, 'info');
                this.logActivity(`Production batches planned for ${res.orderNumber}: ${batches}`, 'info');
            }
            this.logActivity(`Sales order created: ${res.orderNumber} for ${this.orderSummaryText(res)} (Revenue: ${this.fmtMoney(res.totalAmount)})`, 'success');
            this.closeModal('modalSalesOrder');
            await this.loadAllData();
        } catch (err) {}
    }

    async handlePoSubmit(e) {
        e.preventDefault();
        const supplierId = parseInt(document.getElementById('poSupplierId').value);
        if (isNaN(supplierId)) {
            this.showToast('Please select a supplier first.', 'error');
            return;
        }
        const lines = this.readOrderLines('po');
        const error = this.validateOrderLines('po', lines);
        if (error) {
            this.showToast(error, 'error');
            return;
        }

        const notesInput = document.getElementById('poNotes');
        const payload = {
            supplierId,
            notes: (notesInput && notesInput.value.trim()) ? notesInput.value.trim() : null,
            lines: lines.map(l => ({ productId: l.productId, orderedQuantity: l.orderedQuantity, unitPrice: l.unitPrice }))
        };

        const btn = document.getElementById('btnPoSubmit');
        if (btn) btn.disabled = true;
        try {
            const res = await this.api('/purchase-orders', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Purchase Order ${res.poNumber} issued successfully!`, 'success');
            this.logActivity(`Issued Purchase Order ${res.poNumber} to supplier ${res.supplierCode}: ${this.orderSummaryText(res)} (Total: ${this.fmtMoney(res.totalAmount)})`, 'info');
            this.closeModal('modalPurchaseOrder');
            this.poShortage = null;
            await this.loadAllData();
        } catch (err) {
        } finally {
            if (btn) btn.disabled = false;
        }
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

            // One requirement per order line
            const requirements = Array.isArray(res) ? res : (res ? [res] : []);
            const orderNum = requirements[0]?.salesOrderNumber || (order ? order.orderNumber : `Order #${salesOrderId}`);
            const describe = r => `${r.productCode}: need ${r.requiredQuantity} ${r.unit || ''}, stock ${r.currentStockQuantity} ${r.unit || ''}`;
            const shortages = requirements.filter(r => parseFloat(r.shortageQuantity || 0) > 0);
            const lineCount = requirements.length || this.orderLines(order).length;

            if (shortages.length === 0) {
                const scope = lineCount > 1 ? `all ${lineCount} chemicals of Order ${orderNum}` : `Order ${orderNum}`;
                this.showToast(`Stock Ready: sufficient stock for ${scope}!`, 'success');
                this.logActivity(`MRP: Order ${orderNum} has NO shortage (${requirements.map(describe).join('; ')}). Ready to dispatch.`, 'success');
            } else {
                const list = shortages.map(r => `${r.shortageQuantity} ${r.unit || ''} of ${r.productCode}`).join(', ');
                this.showToast(`MRP Shortage for ${orderNum}: ${list}. Redirecting to Procurement to place PO...`, 'warning');
                this.logActivity(`MRP Shortage: Order ${orderNum} is short of ${list}. Please place Purchase Order(s).`, 'warning');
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
            this.logActivity(`Dispatched order ${res.orderNumber} to customer ${res.customerCode}: ${this.orderSummaryText(res)}. Profit: ${this.fmtMoney(res.grossProfit)}.`, 'success');
            await this.loadAllData();
        } catch (err) {
            this.logActivity(`Dispatch failed for Sales Order ID ${salesOrderId}: ${err.message}`, 'danger');
        }
    }

    /** Receive button for a PO: one click for a single-line PO, per-line modal for a multi-line PO. */
    receivePo(purchaseOrderId) {
        const po = this.purchaseOrders.find(p => p.id === purchaseOrderId);
        if (po && this.orderLines(po).length > 1) {
            this.openPoReceiveModal(purchaseOrderId);
        } else {
            this.receiveLot(purchaseOrderId);
        }
    }

    openPoReceiveModal(purchaseOrderId) {
        this.receivingPoId = purchaseOrderId;
        this.renderPoReceiveModal();
        this.openModal('modalPoReceive');
    }

    renderPoReceiveModal() {
        const po = this.purchaseOrders.find(p => p.id === this.receivingPoId);
        const tbody = document.querySelector('#poReceiveLinesTable tbody');
        if (!po || !tbody) return;
        const lines = this.orderLines(po);
        const received = lines.filter(l => this.isLineReceived(l)).length;
        const receivable = this.isPoReceivable(po);

        document.getElementById('poReceiveTitle').innerText = `Receive Purchase Order ${po.poNumber}`;
        document.getElementById('poReceiveSummary').innerText =
            `${po.supplierCode} · ${lines.length} lines · ${received} received · PO total ${this.fmtMoney(po.totalAmount)}. ` +
            (receivable
                ? 'Each delivery is received into its own QUARANTINE lot; a line can arrive in several deliveries.'
                : `This order is ${po.status} and cannot be received.`);

        tbody.innerHTML = lines.map(l => {
            const done = this.isLineReceived(l);
            const outstanding = this.lineOutstanding(l);
            const got = parseFloat(l.receivedQuantity || 0);
            const unit = this.esc(l.unit || '');
            let action;
            if (done) action = '<span class="text-muted">Received</span>';
            else if (!receivable || l.id == null || outstanding <= 0) action = '<span class="text-muted">—</span>';
            else action = `<button class="btn btn-primary btn-sm" onclick="app.receiveLot(${Number(po.id)}, ${Number(l.id)})">Receive</button>`;
            let status;
            if (done) status = '<span class="badge badge-success">RECEIVED</span>';
            else if (!receivable) status = this.poStatusBadge(po.status);
            else if (got > 0) status = '<span class="badge badge-warning">PARTLY RECEIVED</span>';
            else status = '<span class="badge badge-warning">AWAITING</span>';
            return `
                <tr>
                    <td class="mono">${this.esc(l.lineNumber)}</td>
                    <td><span class="badge badge-info">${this.esc(l.productCode)}</span> ${this.esc(l.productName || '')}</td>
                    <td><strong>${this.fmtQty(l.orderedQuantity)} ${unit}</strong></td>
                    <td>${this.fmtQty(got)} ${unit}</td>
                    <td><strong${outstanding > 0 ? ' class="text-warning"' : ''}>${this.fmtQty(outstanding)} ${unit}</strong></td>
                    <td>₹${parseFloat(l.unitPrice || 0).toFixed(2)}</td>
                    <td>${status}</td>
                    <td>${action}</td>
                </tr>`;
        }).join('');
    }

    /** Receives a PO (or one line of a multi-line PO) into a QUARANTINE lot. */
    /** Expiry date under a lot's status; highlighted when expired or within 30 days. */
    expiryCaption(lot) {
        if (!lot.expiryDate) return '';
        const days = Math.floor((new Date(lot.expiryDate + 'T00:00:00') - new Date(new Date().toDateString())) / 86400000);
        const live = ['QUARANTINE', 'RELEASED'].includes(lot.status);
        const color = lot.status === 'EXPIRED' || (live && days < 0) ? 'var(--danger)'
            : (live && days <= 30 ? 'var(--warning)' : 'var(--text-muted)');
        const note = live && days >= 0 && days <= 30 ? ` (${days} day${days === 1 ? '' : 's'} left)` : '';
        return `<div style="font-size: 0.75rem; color: ${color}; margin-top: 3px;">Expires ${this.esc(lot.expiryDate)}${note}</div>`;
    }

    /** Asks for the optional manufacturing / expiry dates, then receives the PO (line) into quarantine. */
    receiveLot(purchaseOrderId, purchaseOrderLineId = null) {
        const po = this.purchaseOrders.find(p => p.id === purchaseOrderId);
        if (po && !this.isPoReceivable(po)) {
            this.showToast(po.status === 'SENT'
                ? `${po.poNumber} is waiting for the supplier to accept it and cannot be received yet.`
                : `${po.poNumber} is ${po.status} and cannot be received.`, 'error');
            return;
        }
        const lines = po ? this.orderLines(po) : [];
        // A single-line PO is received against its only line; a multi-line PO against the chosen line.
        const line = po && purchaseOrderLineId != null
            ? lines.find(l => l.id === purchaseOrderLineId)
            : (lines.length === 1 ? lines[0] : null);
        const outstanding = line ? this.lineOutstanding(line) : null;
        this.pendingReceipt = { purchaseOrderId, purchaseOrderLineId, outstanding };
        const what = line
            ? `${line.productCode} (${this.fmtQty(line.orderedQuantity)} ${line.unit || ''} ordered)`
            : (po ? this.orderSummaryText(po) : '');
        document.getElementById('receiveDetailsSummary').innerText =
            `${po ? po.poNumber : 'Purchase order'}: ${what}. Enter the dates from the supplier's certificate if known.`;
        document.getElementById('formReceiveDetails').reset();
        document.getElementById('receiveExpiryDate').min = this.todayIso();
        const qtyInput = document.getElementById('receiveQuantity');
        const qtyHint = document.getElementById('receiveOutstandingHint');
        if (qtyInput) {
            qtyInput.placeholder = outstanding != null ? String(outstanding) : 'All outstanding';
            if (outstanding != null) qtyInput.max = String(outstanding); else qtyInput.removeAttribute('max');
        }
        if (qtyHint) {
            qtyHint.innerText = outstanding != null
                ? `Outstanding: ${this.fmtQty(outstanding)} ${line.unit || ''}. Leave empty to receive all of it; enter less for a partial delivery.`
                : 'Leave empty to receive everything still outstanding.';
        }
        this.openModal('modalReceiveDetails');
    }

    async handleReceiveDetailsSubmit(e) {
        e.preventDefault();
        if (!this.pendingReceipt) return;
        const manufacturingDate = document.getElementById('receiveManufacturingDate').value || null;
        const expiryDate = document.getElementById('receiveExpiryDate').value || null;
        if (manufacturingDate && expiryDate && expiryDate <= manufacturingDate) {
            this.showToast('Expiry date must be after the manufacturing date.', 'error');
            return;
        }
        const { purchaseOrderId, purchaseOrderLineId, outstanding } = this.pendingReceipt;
        const qtyRaw = document.getElementById('receiveQuantity')?.value.trim() || '';
        let quantity = null;
        if (qtyRaw !== '') {
            quantity = parseFloat(qtyRaw);
            if (!(quantity > 0)) {
                this.showToast('Quantity received must be a positive number.', 'error');
                return;
            }
            if (outstanding != null && quantity > outstanding) {
                this.showToast(`Only ${this.fmtQty(outstanding)} is still outstanding on this line.`, 'error');
                return;
            }
        }
        this.closeModal('modalReceiveDetails');
        this.pendingReceipt = null;
        await this.submitReceipt(purchaseOrderId, purchaseOrderLineId, { manufacturingDate, expiryDate, quantity });
    }

    async submitReceipt(purchaseOrderId, purchaseOrderLineId, dates) {
        if (this.receiveInFlight) return;
        this.receiveInFlight = true;
        const body = { purchaseOrderId };
        if (purchaseOrderLineId != null) body.purchaseOrderLineId = purchaseOrderLineId;
        if (dates.manufacturingDate) body.manufacturingDate = dates.manufacturingDate;
        if (dates.expiryDate) body.expiryDate = dates.expiryDate;
        // Omitted quantity = everything still outstanding on the line.
        if (dates.quantity != null) body.quantity = dates.quantity;
        try {
            const res = await this.api('/inventory/receive', {
                method: 'POST',
                body: JSON.stringify(body)
            });
            const poLabel = res.poNumber || `PO #${purchaseOrderId}`;
            const qtyText = res.quantity != null ? `${this.fmtQty(res.quantity)} ${res.unit || ''} of `.replace(/\s+of/, ' of') : '';
            this.showToast(`Shipment received! Lot ${res.lotNumber} (${qtyText}${res.productCode || 'chemical'}) placed in QUARANTINE`, 'warning');
            this.logActivity(`Dock received ${poLabel}${purchaseOrderLineId != null ? ` line ${res.productCode || purchaseOrderLineId}` : ''}. Generated internal lot: ${res.lotNumber} in QUARANTINE_BAY.`, 'warning');
            await this.loadAllData();

            // Multi-line PO: stay on the receive modal while lines are still open.
            if (purchaseOrderLineId != null && this.receivingPoId === purchaseOrderId) {
                const po = this.purchaseOrders.find(p => p.id === purchaseOrderId);
                const pending = po ? this.orderLines(po).filter(l => !this.isLineReceived(l)).length : 0;
                if (pending > 0) {
                    this.renderPoReceiveModal();
                    return;
                }
                this.closeModal('modalPoReceive');
                this.receivingPoId = null;
                this.showToast(`All lines of ${poLabel} received.`, 'success');
            }
            this.switchTab('inventory');
        } catch (err) {
        } finally {
            this.receiveInFlight = false;
        }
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

    // --- Production: product types, recipes and production batches ---
    /** RAW_MATERIAL (bought, used in recipes, not sold), FINISHED (made and sold, not bought) or BOTH (the default). */
    productTypeOf(product) {
        return (product && product.productType) || 'BOTH';
    }

    isSellable(product) {
        return this.productTypeOf(product) !== 'RAW_MATERIAL';
    }

    canHaveRecipe(product) {
        return this.productTypeOf(product) !== 'RAW_MATERIAL';
    }

    canBeIngredient(product) {
        return this.productTypeOf(product) !== 'FINISHED';
    }

    productTypeBadge(product) {
        const type = this.productTypeOf(product);
        if (type === 'RAW_MATERIAL') {
            return '<span class="badge badge-warning badge-type" title="Bought and used in recipes; not sold">Raw material</span>';
        }
        if (type === 'FINISHED') {
            return '<span class="badge badge-success badge-type" title="Made from a recipe and sold; not bought">Finished</span>';
        }
        return '<span class="badge badge-muted badge-type" title="Can be bought, sold, made and used in recipes">Both</span>';
    }

    /** Plain text (escape before inserting as HTML): "Made by batch #12 (PB-2026-000012)". */
    madeByBatchText(batchId) {
        const batch = this.productionBatches.find(b => b.id === Number(batchId));
        return `Made by batch #${batchId}${batch ? ` (${batch.batchNumber})` : ''}`;
    }

    batchStatusBadge(status) {
        const cls = {
            PLANNED: 'badge-info', IN_PROGRESS: 'badge-warning', COMPLETED: 'badge-success',
            FAILED: 'badge-danger', CANCELLED: 'badge-muted'
        }[status] || 'badge-info';
        return `<span class="badge ${cls}">${this.esc(String(status || '—').replace(/_/g, ' '))}</span>`;
    }

    fmtYield(value) {
        return value == null ? '—' : `${Number(value).toFixed(1)}%`;
    }

    /** Per-unit costs can be fractions of a rupee: 2 to 4 decimals. */
    fmtUnitCost(value) {
        if (value == null) return '—';
        return `₹${Number(value).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 4 })}`;
    }

    tomorrowIso() {
        const d = new Date();
        d.setDate(d.getDate() + 1);
        return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
    }

    recipeFor(productId) {
        return this.recipes.find(r => r.productId === Number(productId)) || null;
    }

    /** The batch shown in the detail modal (freshest copy) or the one in the loaded list. */
    findBatch(batchId) {
        const id = Number(batchId);
        if (this.batchDetail && this.batchDetail.id === id) return this.batchDetail;
        return this.productionBatches.find(b => b.id === id) || null;
    }

    salesOrderNumberFor(salesOrderId) {
        return this.salesOrders.find(so => so.id === Number(salesOrderId))?.orderNumber || null;
    }

    renderProduction() {
        this.renderProductionKpis();
        this.renderProductionBatches();
        this.renderRecipes();
    }

    renderProductionKpis() {
        const batches = this.productionBatches;
        const now = new Date();
        const completedThisMonth = batches.filter(b => {
            if (b.status !== 'COMPLETED' || !b.completedAt) return false;
            const d = new Date(b.completedAt);
            return d.getFullYear() === now.getFullYear() && d.getMonth() === now.getMonth();
        }).length;
        const yields = batches
            .filter(b => b.status === 'COMPLETED' && b.yieldPercent != null)
            .map(b => Number(b.yieldPercent));
        const avgYield = yields.length > 0 ? yields.reduce((s, y) => s + y, 0) / yields.length : null;

        const set = (id, text) => { const el = document.getElementById(id); if (el) el.innerText = text; };
        set('kpiPbPlanned', batches.filter(b => b.status === 'PLANNED').length);
        set('kpiPbInProgress', batches.filter(b => b.status === 'IN_PROGRESS').length);
        set('kpiPbCompletedMonth', completedThisMonth);
        set('kpiPbAvgYield', this.fmtYield(avgYield));
    }

    /** Action buttons for a batch's status; `inDetail` leaves out "View". */
    batchActionButtons(b, inDetail = false) {
        const id = Number(b.id);
        const buttons = [];
        if (b.status === 'PLANNED') {
            if (b.materialsAvailable === false) {
                buttons.push(`<span title="Raw materials are short in released stock. Receive and QC-release them first (see the batch details).">
                    <button class="btn btn-primary btn-sm" disabled>Start</button></span>`);
            } else {
                buttons.push(`<button class="btn btn-primary btn-sm" onclick="app.startBatch(${id})" title="Issue raw materials from released stock (earliest expiry first) and start production">Start</button>`);
            }
            buttons.push(`<button class="btn btn-outline btn-sm" onclick="app.openCancelOrderModal('batch', ${id})" style="border-color: rgba(239, 68, 68, 0.4); color: #f87171;">Cancel</button>`);
        } else if (b.status === 'IN_PROGRESS') {
            buttons.push(`<button class="btn btn-primary btn-sm" onclick="app.openCompleteBatchModal(${id})" title="Record the actual output of this batch">Complete</button>`);
        }
        if (!inDetail) {
            buttons.push(`<button class="btn btn-outline btn-sm" onclick="app.openBatchDetail(${id})">View</button>`);
        }
        return buttons.join('');
    }

    renderProductionBatches() {
        const tbody = document.querySelector('#productionBatchesTable tbody');
        if (!tbody) return;

        let filtered = this.productionBatches;
        if (this.currentBatchFilter !== 'ALL') {
            filtered = filtered.filter(b => b.status === this.currentBatchFilter);
        }
        if (this.searchTerm.batches) {
            const term = this.searchTerm.batches;
            filtered = filtered.filter(b =>
                (b.batchNumber || '').toLowerCase().includes(term) ||
                (b.productCode || '').toLowerCase().includes(term) ||
                (b.productName || '').toLowerCase().includes(term) ||
                (b.outputLotNumber || '').toLowerCase().includes(term)
            );
        }

        if (filtered.length === 0) {
            tbody.innerHTML = `<tr><td colspan="10" class="text-center text-muted">${this.productionBatches.length === 0
                ? 'No production batches yet. Plan one from a recipe, or place a sales order for a product with a recipe.'
                : 'No batches match your filter.'}</td></tr>`;
            return;
        }

        tbody.innerHTML = filtered.map(b => {
            const unit = this.esc(b.unit || '');
            let statusExtra = '';
            if (b.status === 'CANCELLED' && b.cancellationReason) {
                statusExtra = `<small class="cancel-reason">Reason: ${this.esc(b.cancellationReason)}</small>`;
            } else if (b.status === 'PLANNED' && b.materialsAvailable === false) {
                statusExtra = '<small class="cancel-reason text-short">Raw materials short</small>';
            } else if (b.outputLotNumber) {
                statusExtra = `<small class="line-codes">Lot ${this.esc(b.outputLotNumber)}</small>`;
            }
            const soNumber = b.sourceSalesOrderId != null ? this.salesOrderNumberFor(b.sourceSalesOrderId) : null;
            const source = b.sourceSalesOrderId != null
                ? `for sales order #${Number(b.sourceSalesOrderId)}${soNumber ? `<small class="line-codes">${this.esc(soNumber)}</small>` : ''}`
                : '<span class="text-muted">Manual</span>';
            return `
                <tr>
                    <td class="mono"><strong>${this.esc(b.batchNumber)}</strong></td>
                    <td><span class="badge badge-info">${this.esc(b.productCode)}</span><small class="line-codes">${this.esc(b.productName || '')}</small></td>
                    <td><strong>${this.fmtQty(b.plannedQuantity)} ${unit}</strong></td>
                    <td>${b.actualQuantity != null ? `<strong>${this.fmtQty(b.actualQuantity)} ${unit}</strong>` : '<span class="text-muted">—</span>'}</td>
                    <td>${this.batchStatusBadge(b.status)}${statusExtra}</td>
                    <td>${this.fmtYield(b.yieldPercent)}</td>
                    <td>${b.unitCost != null ? this.fmtUnitCost(b.unitCost) : '<span class="text-muted">—</span>'}</td>
                    <td>${this.esc(this.fmtDate(b.plannedDate))}</td>
                    <td>${source}</td>
                    <td><div style="display: flex; gap: 6px; flex-wrap: wrap; align-items: center;">${this.batchActionButtons(b)}</div></td>
                </tr>`;
        }).join('');
    }

    renderRecipes() {
        const tbody = document.querySelector('#recipesTable tbody');
        if (!tbody) return;
        if (this.recipes.length === 0) {
            tbody.innerHTML = '<tr><td colspan="6" class="text-center text-muted">No recipes defined yet. <button class="btn btn-outline btn-sm ml-2" onclick="app.openRecipeModal()">+ New Recipe</button></td></tr>';
            return;
        }
        tbody.innerHTML = this.recipes.map(r => {
            const productId = Number(r.productId);
            const product = this.products.find(p => p.id === productId);
            const ingredients = r.ingredients || [];
            const codes = ingredients.map(i => `${i.productCode} ${this.fmtQty(i.quantity)} ${i.unit || ''}`.trim()).join(', ');
            const canPlan = !product || this.isActiveRecord(product);
            return `
                <tr>
                    <td><span class="badge badge-info">${this.esc(r.productCode)}</span> ${product ? this.inactiveBadge(product) : ''}<small class="line-codes">${this.esc(r.productName || '')}</small></td>
                    <td><strong>${this.fmtQty(r.outputQuantity)} ${this.esc(r.unit || '')}</strong></td>
                    <td><strong>${ingredients.length}</strong> raw material${ingredients.length === 1 ? '' : 's'}<small class="line-codes">${this.esc(codes)}</small></td>
                    <td><strong class="text-warning">${this.fmtUnitCost(r.materialCostPerUnit)}</strong> / ${this.esc(r.unit || '')}<small class="line-codes">${this.fmtMoney(r.materialCostPerRun)} per run</small></td>
                    <td>${this.formatDateTime(r.updatedAt)}</td>
                    <td style="white-space: nowrap;">
                        ${canPlan ? `<button class="btn btn-primary btn-sm" onclick="app.openPlanBatchModal(${productId})">Plan Batch</button>` : ''}
                        <button class="btn btn-outline btn-sm" onclick="app.openRecipeModal(${productId})">Edit</button>
                        <button class="btn btn-outline btn-sm" onclick="app.openDeleteRecipeModal(${productId})" style="border-color: rgba(239, 68, 68, 0.4); color: #f87171;">Delete</button>
                    </td>
                </tr>`;
        }).join('');
    }

    // --- Plan a production batch ---
    plannableRecipes() {
        return this.recipes.filter(r => {
            const product = this.products.find(p => p.id === r.productId);
            return !product || this.isActiveRecord(product);
        });
    }

    openPlanBatchModal(productId = null) {
        const recipes = this.plannableRecipes();
        const select = document.getElementById('pbProductId');
        document.getElementById('formPlanBatch').reset();
        select.innerHTML = recipes.length > 0
            ? recipes.map(r => `<option value="${Number(r.productId)}">${this.esc(r.productCode)} — ${this.esc(r.productName)} (${this.esc(r.unit || '')})</option>`).join('')
            : '<option value="" disabled selected>No products with a recipe. Create a recipe first.</option>';
        if (productId != null && recipes.some(r => r.productId === Number(productId))) {
            select.value = String(Number(productId));
        }
        document.getElementById('pbPlannedDate').value = this.todayIso();
        document.getElementById('btnPlanBatchSubmit').disabled = recipes.length === 0;
        this.onPlanBatchProductChange();
        this.openModal('modalPlanBatch');
    }

    /** A new product choice starts from one recipe run. */
    onPlanBatchProductChange() {
        const recipe = this.recipeFor(parseInt(document.getElementById('pbProductId').value));
        document.getElementById('pbQuantity').value = recipe ? Number(recipe.outputQuantity) : '';
        this.updatePlanBatchPreview();
    }

    /** Scaled ingredient requirement: ingredient qty x quantity / recipe output, against released stock. */
    updatePlanBatchPreview() {
        const recipe = this.recipeFor(parseInt(document.getElementById('pbProductId').value));
        const tbody = document.querySelector('#pbRequirementTable tbody');
        const hint = document.getElementById('pbRequirementHint');
        const unitLabel = document.getElementById('pbQuantityUnit');
        if (unitLabel) unitLabel.innerText = recipe?.unit ? `(${recipe.unit})` : '';
        if (!tbody) return;
        if (!recipe) {
            tbody.innerHTML = '<tr><td colspan="4" class="text-center text-muted">Choose a product with a recipe.</td></tr>';
            if (hint) hint.innerText = '';
            return;
        }
        const qty = parseFloat(document.getElementById('pbQuantity').value);
        const output = Number(recipe.outputQuantity || 0);
        const factor = !isNaN(qty) && qty > 0 && output > 0 ? qty / output : 0;
        let anyShort = false;
        const ingredients = recipe.ingredients || [];
        tbody.innerHTML = ingredients.length === 0
            ? '<tr><td colspan="4" class="text-center text-muted">This recipe has no ingredients.</td></tr>'
            : ingredients.map(i => {
                const unit = this.esc(i.unit || '');
                const required = Number(i.quantity || 0) * factor;
                const product = this.products.find(p => p.id === i.productId);
                const available = product ? Number(product.availableStock || 0) : null;
                const short = available != null && required > available;
                if (short) anyShort = true;
                return `
                    <tr${short ? ' class="row-short"' : ''}>
                        <td><span class="badge badge-info">${this.esc(i.productCode)}</span><small class="line-codes">${this.esc(i.productName || '')}</small></td>
                        <td>${this.fmtQty(i.quantity)} ${unit}</td>
                        <td><strong>${this.fmtQty(required)} ${unit}</strong></td>
                        <td>${available == null ? '<span class="text-muted">—</span>' : `${this.fmtQty(available)} ${unit}${short ? `<small class="cancel-reason text-short">Short ${this.fmtQty(required - available)} ${unit}</small>` : ''}`}</td>
                    </tr>`;
            }).join('');
        if (hint) {
            const estCost = factor > 0 ? Number(recipe.materialCostPerRun || 0) * factor : 0;
            hint.style.color = anyShort ? '#f87171' : '';
            hint.innerText = (factor > 0 ? `Estimated material cost ${this.fmtMoney(estCost)} at current costs. ` : '')
                + (anyShort ? 'Some raw materials are short in released stock: the batch can be planned, but cannot start until they are received and pass QC.' : '');
        }
    }

    async handlePlanBatchSubmit(e) {
        e.preventDefault();
        const productId = parseInt(document.getElementById('pbProductId').value);
        const quantity = parseFloat(document.getElementById('pbQuantity').value);
        if (isNaN(productId)) {
            this.showToast('Please choose a product with a recipe.', 'error');
            return;
        }
        if (isNaN(quantity) || quantity <= 0) {
            this.showToast('Enter a quantity greater than zero.', 'error');
            return;
        }
        const payload = {
            productId,
            quantity,
            plannedDate: document.getElementById('pbPlannedDate').value || null,
            notes: document.getElementById('pbNotes').value.trim() || null
        };
        const btn = document.getElementById('btnPlanBatchSubmit');
        if (btn) btn.disabled = true;
        try {
            const res = await this.api('/production-batches', { method: 'POST', body: JSON.stringify(payload) });
            this.showToast(`Batch ${res.batchNumber} planned: ${this.fmtQty(res.plannedQuantity)} ${res.unit || ''} of ${res.productCode}.`, 'success');
            if (res.materialsAvailable === false) {
                this.showToast(`Raw materials for ${res.batchNumber} are short in released stock. It can start once they are received and pass QC.`, 'warning');
            }
            this.logActivity(`Planned production batch ${res.batchNumber}: ${this.fmtQty(res.plannedQuantity)} ${res.unit || ''} of ${res.productCode}`, 'success');
            this.closeModal('modalPlanBatch');
            await this.loadAllData();
        } catch (err) {
        } finally {
            if (btn) btn.disabled = false;
        }
    }

    // --- Run a batch: start, complete, cancel ---
    async startBatch(batchId) {
        if (this.batchActionInFlight) return;
        this.batchActionInFlight = true;
        try {
            const res = await this.api(`/production-batches/${Number(batchId)}/start`, { method: 'POST' });
            this.showToast(`Batch ${res.batchNumber} started: raw materials issued (${this.fmtMoney(res.materialCost)}).`, 'success');
            this.logActivity(`Started production batch ${res.batchNumber}: issued ${(res.issues || []).length} raw material lot(s), material cost ${this.fmtMoney(res.materialCost)}`, 'info');
            await this.afterBatchAction(res);
        } catch (err) {
            // "raw material short" (409) was shown by api(); refresh so the availability shown is current.
            if (err.status === 409) await this.afterBatchAction(null, batchId);
        } finally {
            this.batchActionInFlight = false;
        }
    }

    /** Reloads everything (stock and lots change with batches) and refreshes the open detail modal. */
    async afterBatchAction(batch, batchId = null) {
        const id = batch ? batch.id : Number(batchId);
        const detailOpen = document.getElementById('modalBatchDetail')?.classList.contains('active') && this.batchDetailId === id;
        if (detailOpen && batch) this.renderBatchDetail(batch);
        await this.loadAllData();
        if (detailOpen && !batch) {
            try {
                const fresh = await this.api(`/production-batches/${id}`);
                if (this.batchDetailId === fresh.id) this.renderBatchDetail(fresh);
            } catch (err) {}
        }
    }

    openCompleteBatchModal(batchId) {
        const b = this.findBatch(batchId);
        if (!b || b.status !== 'IN_PROGRESS') return;
        this.completeBatchId = b.id;
        document.getElementById('formCompleteBatch').reset();
        document.getElementById('completeBatchTitle').innerText = `Complete Batch ${b.batchNumber}`;
        document.getElementById('completeBatchSummary').innerText =
            `${b.productCode} — ${b.productName}: planned ${this.fmtQty(b.plannedQuantity)} ${b.unit || ''}, raw materials issued ${this.fmtMoney(b.materialCost)}. ` +
            'A positive output becomes a QUARANTINE lot that must pass QC before it can be dispatched.';
        document.getElementById('cbActualUnit').innerText = b.unit ? `(${b.unit})` : '';
        document.getElementById('cbActualQty').value = Number(b.plannedQuantity || 0);
        document.getElementById('cbExpiryDate').min = this.tomorrowIso();
        this.updateCompleteBatchPreview();
        this.openModal('modalCompleteBatch');
        document.getElementById('cbActualQty').focus();
    }

    /** Live yield (actual / planned x 100) and waste while the actual output is typed. */
    updateCompleteBatchPreview() {
        const b = this.findBatch(this.completeBatchId);
        if (!b) return;
        const yieldEl = document.getElementById('cbYield');
        const wasteEl = document.getElementById('cbWaste');
        const outcomeEl = document.getElementById('cbOutcome');
        const btn = document.getElementById('btnCompleteBatchSubmit');
        const raw = document.getElementById('cbActualQty').value;
        const actual = parseFloat(raw);
        const planned = Number(b.plannedQuantity || 0);
        const unit = b.unit || '';
        if (raw === '' || isNaN(actual) || actual < 0) {
            yieldEl.innerText = '—';
            yieldEl.style.color = '';
            wasteEl.innerText = '—';
            outcomeEl.innerText = 'Enter the actual output (0 or more).';
            outcomeEl.style.color = '';
            return;
        }
        const yieldPct = planned > 0 ? (actual / planned) * 100 : 0;
        yieldEl.innerText = `${yieldPct.toFixed(1)}%`;
        yieldEl.style.color = yieldPct >= 95 ? '#34d399' : yieldPct >= 80 ? '#fbbf24' : '#f87171';
        wasteEl.innerText = `${this.fmtQty(Math.max(0, planned - actual))} ${unit}`.trim();
        if (actual > 0) {
            outcomeEl.innerText = `COMPLETED: output lot of ${this.fmtQty(actual)} ${unit} to QC quarantine`.trim();
            outcomeEl.style.color = '#34d399';
            if (btn) btn.innerText = 'Complete Batch';
        } else {
            outcomeEl.innerText = 'FAILED: no output lot is made';
            outcomeEl.style.color = '#f87171';
            if (btn) btn.innerText = 'Mark Batch Failed';
        }
    }

    async handleCompleteBatchSubmit(e) {
        e.preventDefault();
        const b = this.findBatch(this.completeBatchId);
        if (!b) return;
        const actual = parseFloat(document.getElementById('cbActualQty').value);
        if (isNaN(actual) || actual < 0) {
            this.showToast('Enter the actual output: 0 or more.', 'error');
            return;
        }
        const expiryDate = document.getElementById('cbExpiryDate').value || null;
        if (expiryDate && expiryDate <= this.todayIso()) {
            this.showToast('The expiry date must be in the future.', 'error');
            return;
        }
        const btn = document.getElementById('btnCompleteBatchSubmit');
        if (btn) btn.disabled = true;
        try {
            const res = await this.api(`/production-batches/${Number(b.id)}/complete`, {
                method: 'POST',
                body: JSON.stringify({ actualQuantity: actual, expiryDate })
            });
            if (res.status === 'FAILED') {
                this.showToast(`Batch ${res.batchNumber} marked FAILED: no output.`, 'warning');
                this.logActivity(`Production batch ${res.batchNumber} failed (no output)`, 'warning');
            } else {
                this.showToast(`Batch ${res.batchNumber} completed: ${this.fmtQty(res.actualQuantity)} ${res.unit || ''} (yield ${this.fmtYield(res.yieldPercent)}), unit cost ${this.fmtUnitCost(res.unitCost)}. Lot ${res.outputLotNumber || ''} is in QC quarantine.`, 'success');
                this.logActivity(`Completed production batch ${res.batchNumber}: ${this.fmtQty(res.actualQuantity)} ${res.unit || ''}, yield ${this.fmtYield(res.yieldPercent)}, output lot ${res.outputLotNumber || '—'}`, 'success');
            }
            this.closeModal('modalCompleteBatch');
            this.completeBatchId = null;
            await this.afterBatchAction(res);
        } catch (err) {
        } finally {
            if (btn) btn.disabled = false;
        }
    }

    openCancelBatchModal(batchId) {
        const b = this.findBatch(batchId);
        if (!b || b.status !== 'PLANNED') return;
        this.cancelTarget = { kind: 'batch', id: b.id };
        document.getElementById('cancelOrderTitle').innerText = `Cancel Production Batch ${b.batchNumber}`;
        document.getElementById('cancelOrderDescription').innerText =
            `The planned batch of ${this.fmtQty(b.plannedQuantity)} ${b.unit || ''} ${b.productCode} will be cancelled and cannot be started. This cannot be undone.`;
        document.getElementById('formCancelOrder').reset();
        document.getElementById('cancelReasonCount').innerText = '0';
        this.setCancelModalLabels('Keep Batch', 'Cancel Batch', 'e.g. Order withdrawn, batch no longer needed');
        this.openModal('modalCancelOrder');
        document.getElementById('cancelReason').focus();
    }

    // --- Batch detail: components, lots issued (traceability), costs ---
    async openBatchDetail(batchId) {
        const id = Number(batchId);
        this.batchDetailId = id;
        const cached = this.productionBatches.find(b => b.id === id);
        if (cached) {
            this.renderBatchDetail(cached);
        } else {
            this.batchDetail = null;
            document.getElementById('batchDetailTitle').innerText = `Production Batch #${id}`;
            document.getElementById('batchDetailBody').innerHTML = '<p class="text-muted">Loading batch...</p>';
        }
        this.openModal('modalBatchDetail');
        try {
            const fresh = await this.api(`/production-batches/${id}`);
            if (this.batchDetailId === fresh.id) this.renderBatchDetail(fresh);
        } catch (err) {
            if (!cached) document.getElementById('batchDetailBody').innerHTML = `<p class="text-muted">${this.esc(err.message || 'Could not load the batch.')}</p>`;
        }
    }

    renderBatchDetail(b) {
        this.batchDetail = b;
        this.batchDetailId = b.id;
        const unit = this.esc(b.unit || '');
        const isPlanned = b.status === 'PLANNED';
        document.getElementById('batchDetailTitle').innerText = `Production Batch ${b.batchNumber}`;

        const outputLot = b.outputLotId != null ? this.materialLots.find(l => l.id === b.outputLotId) : null;
        const soNumber = b.sourceSalesOrderId != null ? this.salesOrderNumberFor(b.sourceSalesOrderId) : null;
        const fact = (label, value) => `<div class="batch-fact"><span>${label}</span><span>${value}</span></div>`;
        const facts = [
            fact('Product', `<strong>${this.esc(b.productCode)}</strong> — ${this.esc(b.productName || '')}`),
            fact('Status', this.batchStatusBadge(b.status)),
            fact('Planned', `<strong>${this.fmtQty(b.plannedQuantity)} ${unit}</strong>`),
            fact('Actual', b.actualQuantity != null ? `<strong>${this.fmtQty(b.actualQuantity)} ${unit}</strong>` : '—'),
            fact('Yield', this.fmtYield(b.yieldPercent)),
            fact('Waste / Loss', b.wasteQuantity != null ? `${this.fmtQty(b.wasteQuantity)} ${unit}` : '—'),
            fact('Planned Date', this.esc(this.fmtDate(b.plannedDate))),
            fact('Started', b.startedAt ? this.formatDateTime(b.startedAt) : '—'),
            fact('Completed', b.completedAt ? this.formatDateTime(b.completedAt) : '—'),
            fact('Source', b.sourceSalesOrderId != null
                ? `for sales order #${Number(b.sourceSalesOrderId)}${soNumber ? ` (${this.esc(soNumber)})` : ''}`
                : 'Planned manually'),
            fact('Output Lot', b.outputLotNumber
                ? `<span class="mono">${this.esc(b.outputLotNumber)}</span>${outputLot ? ` ${this.getStatusBadge(outputLot.status)}` : ''}`
                : '—'),
            fact('Created', this.formatDateTime(b.createdAt))
        ].join('');

        const components = b.components || [];
        const componentRows = components.length === 0
            ? `<tr><td colspan="${isPlanned ? 5 : 3}" class="text-center text-muted">No components.</td></tr>`
            : components.map(c => {
                const cu = this.esc(c.unit || '');
                const short = isPlanned && Number(c.shortQuantity || 0) > 0;
                return `
                    <tr${short ? ' class="row-short"' : ''}>
                        <td><span class="badge badge-info">${this.esc(c.productCode)}</span><small class="line-codes">${this.esc(c.productName || '')}</small></td>
                        <td><strong>${this.fmtQty(c.requiredQuantity)} ${cu}</strong></td>
                        <td>${c.issuedQuantity != null ? `${this.fmtQty(c.issuedQuantity)} ${cu}` : '—'}</td>
                        ${isPlanned ? `
                        <td>${c.availableQuantity != null ? `${this.fmtQty(c.availableQuantity)} ${cu}` : '—'}</td>
                        <td>${short ? `<strong class="text-short">${this.fmtQty(c.shortQuantity)} ${cu}</strong>` : '<span class="text-success">None</span>'}</td>` : ''}
                    </tr>`;
            }).join('');

        const issues = b.issues || [];
        const issueRows = issues.length === 0
            ? `<tr><td colspan="5" class="text-center text-muted">${isPlanned ? 'Raw materials are issued from released lots when the batch starts.' : 'No raw material lots were issued.'}</td></tr>`
            : issues.map(i => {
                const lotUnit = this.esc(components.find(c => c.productCode === i.productCode)?.unit || '');
                return `
                    <tr>
                        <td class="mono"><strong>${this.esc(i.lotNumber)}</strong></td>
                        <td><span class="badge badge-info">${this.esc(i.productCode)}</span></td>
                        <td>${this.fmtQty(i.quantity)} ${lotUnit}</td>
                        <td>${this.fmtUnitCost(i.unitCost)}</td>
                        <td>${this.fmtMoney(Number(i.quantity || 0) * Number(i.unitCost || 0))}</td>
                    </tr>`;
            }).join('');

        const material = b.materialCost != null ? Number(b.materialCost) : null;
        const conversion = b.conversionCost != null ? Number(b.conversionCost) : null;
        const costBox = `
            <div class="order-summary-box" style="margin-bottom: 18px;">
                <div class="summary-line"><span>Material cost (lots issued):</span><strong>${material != null ? this.fmtMoney(material) : '—'}</strong></div>
                <div class="summary-line text-muted"><span>Conversion cost (labour, energy, overhead):</span><span>${conversion != null ? this.fmtMoney(conversion) : '—'}</span></div>
                <div class="summary-line text-muted"><span>Total cost:</span><span>${material != null || conversion != null ? this.fmtMoney((material || 0) + (conversion || 0)) : '—'}</span></div>
                <div class="summary-line summary-profit"><span>Unit cost of output:</span><strong>${b.unitCost != null ? `${this.fmtUnitCost(b.unitCost)} / ${unit}` : '—'}</strong></div>
            </div>`;

        const notes = [
            b.notes ? `<p style="margin: 0 0 8px 0;"><strong>Notes:</strong> ${this.esc(b.notes)}</p>` : '',
            b.cancellationReason ? `<p style="margin: 0 0 8px 0; color: #f87171;"><strong>Cancellation reason:</strong> ${this.esc(b.cancellationReason)}</p>` : ''
        ].join('');

        document.getElementById('batchDetailBody').innerHTML = `
            <div class="batch-facts">${facts}</div>
            ${isPlanned && b.materialsAvailable === false ? '<div class="order-lines-banner">Raw materials are short in released stock (highlighted below). Receive them and pass QC before starting this batch.</div>' : ''}
            <h4 class="modal-section-title">Components</h4>
            <div class="table-responsive" style="margin-bottom: 18px;">
                <table class="data-table">
                    <thead><tr><th>Raw Material</th><th>Required</th><th>Issued</th>${isPlanned ? '<th>Available</th><th>Short</th>' : ''}</tr></thead>
                    <tbody>${componentRows}</tbody>
                </table>
            </div>
            <h4 class="modal-section-title">Lots Issued (Traceability)</h4>
            <div class="table-responsive" style="margin-bottom: 18px;">
                <table class="data-table">
                    <thead><tr><th>Lot</th><th>Raw Material</th><th>Quantity</th><th>Unit Cost</th><th>Value</th></tr></thead>
                    <tbody>${issueRows}</tbody>
                </table>
            </div>
            <h4 class="modal-section-title">Costs</h4>
            ${costBox}
            ${notes}`;

        document.getElementById('batchDetailFooter').innerHTML = `
            ${this.batchActionButtons(b, true)}
            <button type="button" class="btn btn-primary" onclick="app.closeModal('modalBatchDetail')">Close</button>`;
    }

    // --- Recipe editor ---
    recipeLineRows() {
        const container = document.getElementById('recipeLinesContainer');
        return container ? [...container.querySelectorAll('.recipe-line-row')] : [];
    }

    recipeTargetProductId() {
        return this.editingRecipeProductId != null
            ? this.editingRecipeProductId
            : parseInt(document.getElementById('recipeProductId').value);
    }

    openRecipeModal(productId = null) {
        const recipe = productId != null ? this.recipeFor(productId) : null;
        if (productId != null && !recipe) return;
        this.editingRecipeProductId = recipe ? recipe.productId : null;
        document.getElementById('formRecipe').reset();

        const select = document.getElementById('recipeProductId');
        if (recipe) {
            select.innerHTML = `<option value="${Number(recipe.productId)}">${this.esc(recipe.productCode)} — ${this.esc(recipe.productName)} (${this.esc(recipe.unit || '')})</option>`;
            select.disabled = true;
            select.title = 'Cannot be changed: delete this recipe and create a new one for another product';
        } else {
            // Products that can be made (FINISHED / BOTH), active, without a recipe yet.
            const candidates = this.products.filter(p => this.canHaveRecipe(p) && this.isActiveRecord(p) && !this.recipeFor(p.id));
            select.innerHTML = candidates.length > 0
                ? candidates.map(p => `<option value="${Number(p.id)}">${this.esc(p.code)} — ${this.esc(p.name)} (${this.esc(p.unitOfMeasure)})</option>`).join('')
                : '<option value="" disabled selected>Every finished product already has a recipe.</option>';
            select.disabled = false;
            select.title = '';
        }
        document.getElementById('recipeModalTitle').innerText = recipe ? `Edit Recipe — ${recipe.productCode}` : 'New Recipe';
        document.getElementById('recipeOutputQty').value = recipe ? Number(recipe.outputQuantity) : 100;
        document.getElementById('recipeNotes').value = recipe?.notes || '';

        document.getElementById('recipeLinesContainer').innerHTML = '';
        if (recipe && (recipe.ingredients || []).length > 0) {
            recipe.ingredients.forEach(i => this.addRecipeLine(i.productId, i.quantity));
        } else {
            this.addRecipeLine();
        }
        this.updateRecipeOutputUnit();
        this.openModal('modalRecipe');
    }

    updateRecipeOutputUnit() {
        const productId = this.recipeTargetProductId();
        const product = this.products.find(p => p.id === productId);
        const unit = product?.unitOfMeasure || this.recipeFor(productId)?.unit || '';
        document.getElementById('recipeOutputUnit').innerText = unit ? `(${unit})` : '';
    }

    addRecipeLine(productId = null, quantity = null) {
        const container = document.getElementById('recipeLinesContainer');
        if (!container) return;
        const row = document.createElement('div');
        row.className = 'recipe-line-row';
        // Static markup only; product names are added as <option> text in refreshRecipeLineOptions.
        row.innerHTML = `
            <select class="recipe-line-product" required aria-label="Raw material"></select>
            <input type="number" class="recipe-line-qty" min="0.0001" step="any" required aria-label="Quantity per run">
            <span class="line-unit"></span>
            <button type="button" class="btn-line-remove" title="Remove this ingredient" aria-label="Remove this ingredient">&times;</button>`;
        if (productId != null) row.dataset.productId = String(Number(productId));
        row.querySelector('.recipe-line-qty').value = quantity != null ? Number(quantity) : '';
        container.appendChild(row);
        this.refreshRecipeLineOptions();
    }

    removeRecipeLine(row) {
        if (!row || this.recipeLineRows().length <= 1) return;
        row.remove();
        this.refreshRecipeLineOptions();
    }

    /**
     * Rebuilds each ingredient list: RAW_MATERIAL / BOTH products other than the recipe's own product,
     * each usable once. A row whose choice became invalid moves to the first free raw material.
     */
    refreshRecipeLineOptions() {
        const recipeProductId = this.recipeTargetProductId();
        const rows = this.recipeLineRows();
        const selected = rows.map(r => parseInt(r.querySelector('.recipe-line-product').value || r.dataset.productId));
        const choices = this.products.filter(p =>
            this.canBeIngredient(p) && p.id !== recipeProductId && (this.isActiveRecord(p) || selected.includes(p.id)));

        rows.forEach((row, idx) => {
            const select = row.querySelector('.recipe-line-product');
            const taken = new Set(selected.filter((id, j) => j !== idx && !isNaN(id)));
            let current = selected[idx];
            if (isNaN(current) || !choices.some(c => c.id === current) || taken.has(current)) {
                const free = choices.find(c => !taken.has(c.id));
                current = free ? free.id : NaN;
                selected[idx] = current;
            }
            select.innerHTML = choices.length > 0
                ? choices.map(c => `<option value="${Number(c.id)}"${taken.has(c.id) ? ' disabled' : ''}>${this.esc(c.code)} — ${this.esc(c.name)}${taken.has(c.id) ? ' (already in recipe)' : ''}</option>`).join('')
                : '<option value="" disabled selected>No raw materials registered</option>';
            if (!isNaN(current)) select.value = String(current);
            delete row.dataset.productId;
            const product = this.products.find(p => p.id === current);
            row.querySelector('.line-unit').innerText = product?.unitOfMeasure || '';
            row.querySelector('.btn-line-remove').disabled = rows.length <= 1;
        });
        const addBtn = document.getElementById('btnRecipeAddLine');
        if (addBtn) addBtn.disabled = choices.length === 0 || rows.length >= choices.length;
    }

    async handleRecipeSubmit(e) {
        e.preventDefault();
        const productId = this.recipeTargetProductId();
        if (isNaN(productId)) {
            this.showToast('Please choose the finished product this recipe makes.', 'error');
            return;
        }
        const outputQuantity = parseFloat(document.getElementById('recipeOutputQty').value);
        if (isNaN(outputQuantity) || outputQuantity <= 0) {
            this.showToast('Enter an output quantity greater than zero.', 'error');
            return;
        }
        const ingredients = this.recipeLineRows().map(row => ({
            productId: parseInt(row.querySelector('.recipe-line-product').value),
            quantity: parseFloat(row.querySelector('.recipe-line-qty').value)
        }));
        if (ingredients.length === 0) {
            this.showToast('Add at least one raw material.', 'error');
            return;
        }
        const seen = new Set();
        for (const ing of ingredients) {
            const code = this.products.find(p => p.id === ing.productId)?.code || 'an ingredient';
            if (isNaN(ing.productId)) {
                this.showToast('Please choose a raw material on every line.', 'error');
                return;
            }
            if (seen.has(ing.productId)) {
                this.showToast(`${code} is in the recipe twice. Each raw material can appear only once.`, 'error');
                return;
            }
            seen.add(ing.productId);
            if (isNaN(ing.quantity) || ing.quantity <= 0) {
                this.showToast(`Enter a quantity greater than zero for ${code}.`, 'error');
                return;
            }
        }
        const payload = {
            outputQuantity,
            notes: document.getElementById('recipeNotes').value.trim() || null,
            ingredients
        };
        const btn = document.getElementById('btnRecipeSubmit');
        if (btn) btn.disabled = true;
        try {
            const res = await this.api(`/recipes/${productId}`, { method: 'PUT', body: JSON.stringify(payload) });
            this.showToast(`Recipe for ${res.productCode} saved: material cost ${this.fmtUnitCost(res.materialCostPerUnit)} per ${res.unit || 'unit'}.`, 'success');
            this.logActivity(`Saved recipe for ${res.productCode}: ${(res.ingredients || []).length} raw material(s) per ${this.fmtQty(res.outputQuantity)} ${res.unit || ''}, material cost ${this.fmtUnitCost(res.materialCostPerUnit)}/${res.unit || 'unit'}`, 'success');
            this.closeModal('modalRecipe');
            this.editingRecipeProductId = null;
            await this.loadAllData();
        } catch (err) {
        } finally {
            if (btn) btn.disabled = false;
        }
    }

    openDeleteRecipeModal(productId) {
        const recipe = this.recipeFor(productId);
        if (!recipe) return;
        this.deleteRecipeProductId = recipe.productId;
        document.getElementById('deleteRecipeText').innerText =
            `The recipe for ${recipe.productCode} — ${recipe.productName} will be deleted. ` +
            'New production batches cannot be planned for this product until it has a recipe again.';
        this.openModal('modalDeleteRecipe');
    }

    async confirmDeleteRecipe() {
        const productId = this.deleteRecipeProductId;
        if (productId == null) return;
        const recipe = this.recipeFor(productId);
        const btn = document.getElementById('btnDeleteRecipeConfirm');
        if (btn) btn.disabled = true;
        try {
            await this.api(`/recipes/${Number(productId)}`, { method: 'DELETE' });
            const code = recipe?.productCode || `product #${productId}`;
            this.showToast(`Recipe for ${code} deleted.`, 'success');
            this.logActivity(`Deleted recipe for ${code}`, 'warning');
            this.closeModal('modalDeleteRecipe');
            this.deleteRecipeProductId = null;
            await this.loadAllData();
        } catch (err) {
        } finally {
            if (btn) btn.disabled = false;
        }
    }

    // --- GST invoices and payments ---
    /** Invoice of a sales order from the loaded list (cancelled ones too), or null. */
    invoiceForSalesOrder(salesOrderId) {
        return this.invoices.find(inv => inv.salesOrderId === salesOrderId) || null;
    }

    isInvoiceOpen(inv) {
        return !!inv && (inv.status === 'ISSUED' || inv.status === 'PARTIALLY_PAID');
    }

    renderInvoices() {
        this.renderInvoiceKpis();
        this.renderInvoiceTable();
        this.renderOutstandingReport();
    }

    renderInvoiceKpis() {
        const total = this.outstandingReport?.total;
        const outstanding = total
            ? Number(total.outstanding || 0)
            : this.invoices.filter(i => this.isInvoiceOpen(i)).reduce((s, i) => s + Number(i.outstandingAmount || 0), 0);
        const overdue = total ? Math.max(0, Number(total.outstanding || 0) - Number(total.notYetDue || 0)) : 0;
        const unpaid = total && total.openInvoices != null
            ? Number(total.openInvoices)
            : this.invoices.filter(i => this.isInvoiceOpen(i)).length;

        const outEl = document.getElementById('kpiInvOutstanding');
        if (outEl) outEl.innerText = this.fmtMoney(outstanding);
        const overdueEl = document.getElementById('kpiInvOverdue');
        if (overdueEl) {
            overdueEl.innerText = this.fmtMoney(overdue);
            overdueEl.style.color = overdue > 0 ? '#f87171' : '#34d399';
        }
        const unpaidEl = document.getElementById('kpiInvUnpaid');
        if (unpaidEl) unpaidEl.innerText = unpaid;
    }

    renderInvoiceTable() {
        const tbody = document.querySelector('#invoicesTable tbody');
        if (!tbody) return;

        let filtered = this.invoices;
        if (this.currentInvoiceFilter !== 'ALL') {
            filtered = filtered.filter(i => i.status === this.currentInvoiceFilter);
        }
        if (this.searchTerm.invoices) {
            const term = this.searchTerm.invoices;
            filtered = filtered.filter(i =>
                (i.invoiceNumber || '').toLowerCase().includes(term) ||
                (i.buyerName || '').toLowerCase().includes(term) ||
                (i.customerCode || '').toLowerCase().includes(term) ||
                (i.salesOrderNumber || '').toLowerCase().includes(term)
            );
        }

        if (filtered.length === 0) {
            tbody.innerHTML = `<tr><td colspan="10" class="text-center text-muted">${this.invoices.length === 0
                ? 'No invoices issued yet. Invoices are created automatically when a sales order is delivered.'
                : 'No invoices match your filter.'}</td></tr>`;
            return;
        }

        tbody.innerHTML = filtered.map(inv => {
            const id = Number(inv.id);
            const open = this.isInvoiceOpen(inv);
            const outstanding = Number(inv.outstandingAmount || 0);
            const actions = [
                `<button class="btn btn-outline btn-sm" onclick="app.openInvoice(${id})">View</button>`,
                open ? `<button class="btn btn-primary btn-sm" onclick="app.openInvoicePaymentModal(${id})">Record Payment</button>` : '',
                inv.status === 'ISSUED'
                    ? `<button class="btn btn-outline btn-sm" onclick="app.openCancelOrderModal('invoice', ${id})" style="border-color: rgba(239, 68, 68, 0.4); color: #f87171;">Cancel</button>`
                    : ''
            ].join('');
            return `
                <tr>
                    <td class="mono"><strong>${this.esc(inv.invoiceNumber)}</strong></td>
                    <td>${this.esc(this.fmtDate(inv.invoiceDate))}</td>
                    <td><strong>${this.esc(inv.buyerName || '—')}</strong><small class="line-codes">${this.esc(inv.customerCode || '')}</small></td>
                    <td class="mono">${this.esc(inv.salesOrderNumber || '—')}</td>
                    <td><strong>${this.fmtMoney(inv.grandTotal)}</strong></td>
                    <td>${this.fmtMoney(inv.amountPaid)}</td>
                    <td><strong${open && outstanding > 0 ? ' class="text-warning"' : ''}>${this.fmtMoney(outstanding)}</strong></td>
                    <td>${this.invoiceDueCell(inv)}</td>
                    <td>${this.invoiceStatusBadge(inv.status)}${inv.status === 'CANCELLED' && inv.cancellationReason ? `<small class="cancel-reason">Reason: ${this.esc(inv.cancellationReason)}</small>` : ''}</td>
                    <td><div style="display: flex; gap: 6px; flex-wrap: wrap; align-items: center;">${actions}</div></td>
                </tr>`;
        }).join('');
    }

    /** Due date, in red with "N days overdue" for open invoices past it. */
    invoiceDueCell(inv) {
        const due = this.esc(this.fmtDate(inv.dueDate));
        const days = Number(inv.daysOverdue || 0);
        if (!this.isInvoiceOpen(inv) || days <= 0) return due;
        return `<strong style="color: #f87171;">${due}</strong><small class="cancel-reason" style="color: #f87171;">${days} day${days === 1 ? '' : 's'} overdue</small>`;
    }

    renderOutstandingReport() {
        const tbody = document.querySelector('#outstandingTable tbody');
        if (!tbody) return;
        const report = this.outstandingReport;
        const asOfEl = document.getElementById('outstandingAsOf');
        if (asOfEl) {
            asOfEl.innerText = report?.asOf
                ? `Receivables ageing by days past the due date, as of ${this.fmtDate(report.asOf)}`
                : 'Receivables ageing by days past the due date';
        }
        const rows = report?.customers || [];
        if (rows.length === 0) {
            tbody.innerHTML = '<tr><td colspan="9" class="text-center text-muted">Nothing outstanding: every invoice is paid or cancelled.</td></tr>';
            return;
        }
        const bucket = (value, overdue) => {
            const n = Number(value || 0);
            if (n === 0) return '<span class="text-muted">—</span>';
            return overdue ? `<span style="color: #f87171;">${this.fmtMoney(n)}</span>` : this.fmtMoney(n);
        };
        const row = (r, isTotal, idx) => `
            <tr${isTotal ? ' style="background: rgba(148, 163, 184, 0.08); font-weight: 700;"' : ''}>
                <td>${isTotal ? '<strong>Total</strong>' : `<strong>${this.esc(r.customerName || '—')}</strong><small class="line-codes">${this.esc(r.customerCode || '')}</small>`}</td>
                <td>${this.esc(r.openInvoices ?? 0)}</td>
                <td><strong>${this.fmtMoney(r.outstanding)}</strong></td>
                <td>${bucket(r.notYetDue, false)}</td>
                <td>${bucket(r.days1to30, true)}</td>
                <td>${bucket(r.days31to60, true)}</td>
                <td>${bucket(r.days61to90, true)}</td>
                <td>${bucket(r.over90Days, true)}</td>
                <td>${isTotal ? '' : `<button class="btn btn-outline btn-sm" onclick="app.showInvoicesForCustomer(${Number(idx)})">Invoices</button>`}</td>
            </tr>`;
        tbody.innerHTML = rows.map((r, idx) => row(r, false, idx)).join('') + (report.total ? row(report.total, true) : '');
    }

    /** Filters the invoice table to one customer of the outstanding report (by row index). */
    showInvoicesForCustomer(rowIndex) {
        const customerCode = this.outstandingReport?.customers?.[rowIndex]?.customerCode;
        if (!customerCode) return;
        const input = document.getElementById('searchInvoices');
        if (input) input.value = customerCode;
        this.searchTerm.invoices = String(customerCode || '').toLowerCase();
        this.currentInvoiceFilter = 'ALL';
        document.querySelectorAll('.invoice-filter').forEach(b => b.classList.toggle('active', b.dataset.filter === 'ALL'));
        this.renderInvoiceTable();
        document.getElementById('invoicesTable')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }

    invoiceStatusBadge(status) {
        const styles = {
            ISSUED: ['badge-info', 'Unpaid'],
            PARTIALLY_PAID: ['badge-warning', 'Partly paid'],
            PAID: ['badge-success', 'Paid'],
            CANCELLED: ['badge-danger', 'Cancelled']
        };
        const style = styles[status];
        if (!style) return this.getStatusBadge(status);
        return `<span class="badge ${style[0]}" title="${this.esc(status)}">${style[1]}</span>`;
    }

    /** Opens an invoice by id (fresh from the server). */
    async openInvoice(invoiceId) {
        try {
            const inv = await this.api(`/invoices/${Number(invoiceId)}`);
            this.showInvoiceModal(inv);
        } catch (err) {}
    }

    /** Invoice of a delivered sales order; when none exists (404) the modal offers to issue one. */
    async openInvoiceForSalesOrder(salesOrderId) {
        try {
            const inv = await this.api(`/invoices/sales-order/${Number(salesOrderId)}`, { quietStatuses: [404] });
            this.showInvoiceModal(inv);
        } catch (err) {
            if (err.status === 404) this.showIssueInvoicePrompt(salesOrderId);
        }
    }

    showIssueInvoicePrompt(salesOrderId) {
        const so = this.salesOrders.find(o => o.id === salesOrderId);
        const number = so ? so.orderNumber : `#${salesOrderId}`;
        this.invoiceView = { salesOrderId };
        document.getElementById('invoiceModalTitle').innerText = `No Invoice for ${number}`;
        document.getElementById('invoiceModalBody').innerHTML = `
            <p style="margin: 0 0 10px 0; font-size: 0.92rem; line-height: 1.6; color: var(--text-primary);">
                Sales order <strong class="mono">${this.esc(number)}</strong>${so ? ` for <strong>${this.esc(so.customerCode)}</strong> (${this.esc(this.orderSummaryText(so))}, ${this.fmtMoney(so.totalAmount)})` : ''}
                was delivered but has no GST tax invoice yet. This happens for orders delivered before invoicing was introduced.
            </p>
            <p class="section-subtitle" style="margin: 0;">Issuing assigns the next invoice number, dated today, with GST computed from each product's HSN code and rate and the customer's state.</p>`;
        document.getElementById('invoiceModalFooter').innerHTML = `
            <button type="button" class="btn btn-secondary" onclick="app.closeModal('modalInvoice')">Close</button>
            <button type="button" class="btn btn-primary" id="btnIssueInvoice" onclick="app.issueInvoiceForSalesOrder(${Number(salesOrderId)})">Issue Invoice</button>`;
        this.openModal('modalInvoice');
    }

    async issueInvoiceForSalesOrder(salesOrderId) {
        const btn = document.getElementById('btnIssueInvoice');
        if (btn) btn.disabled = true;
        try {
            const inv = await this.api(`/invoices/sales-order/${Number(salesOrderId)}`, { method: 'POST' });
            this.showToast(`Invoice ${inv.invoiceNumber} issued for ${inv.salesOrderNumber}: ${this.fmtMoney(inv.grandTotal)}.`, 'success');
            this.logActivity(`Issued invoice ${inv.invoiceNumber} for ${inv.salesOrderNumber}.`, 'success');
            this.showInvoiceModal(inv);
            await this.loadAllData();
        } catch (err) {
            if (btn) btn.disabled = false;
        }
    }

    showInvoiceModal(inv) {
        if (!inv) return;
        this.invoiceView = { invoice: inv };
        document.getElementById('invoiceModalTitle').innerText = `Tax Invoice ${inv.invoiceNumber}`;
        document.getElementById('invoiceModalBody').innerHTML = this.taxInvoiceHtml(inv, { showRecordedBy: true });
        const id = Number(inv.id);
        document.getElementById('invoiceModalFooter').innerHTML = `
            ${inv.status === 'ISSUED' ? `<button type="button" class="btn btn-outline" onclick="app.openCancelOrderModal('invoice', ${id})" style="border-color: rgba(239, 68, 68, 0.4); color: #f87171; margin-right: auto;">Cancel Invoice</button>` : ''}
            ${this.isInvoiceOpen(inv) ? `<button type="button" class="btn btn-primary" onclick="app.openInvoicePaymentModal(${id})">Record Payment</button>` : ''}
            <button type="button" class="btn btn-secondary" onclick="app.printInvoice()">Print</button>
            <button type="button" class="btn btn-secondary" onclick="app.closeModal('modalInvoice')">Close</button>`;
        this.openModal('modalInvoice');
    }

    /** Re-renders the invoice modal after a payment or cancellation, if it shows that invoice. */
    refreshInvoiceView(inv) {
        const shown = this.invoiceView?.invoice;
        const modal = document.getElementById('modalInvoice');
        if (shown && inv && shown.id === inv.id && modal?.classList.contains('active')) {
            this.showInvoiceModal(inv);
        }
    }

    printInvoice() {
        document.body.classList.add('print-invoice');
        // The class only affects print media; the 'afterprint' listener removes it again.
        window.print();
    }

    openInvoicePaymentModal(invoiceId) {
        const shown = this.invoiceView?.invoice;
        const inv = shown && shown.id === invoiceId ? shown : this.invoices.find(i => i.id === invoiceId);
        if (!inv || !this.isInvoiceOpen(inv)) return;
        this.paymentInvoiceId = invoiceId;
        const outstanding = Number(inv.outstandingAmount || 0);
        document.getElementById('formInvoicePayment').reset();
        document.getElementById('invoicePaymentTitle').innerText = `Record Payment — ${inv.invoiceNumber}`;
        document.getElementById('invoicePaymentSummary').innerText =
            `${inv.buyerName || inv.customerCode} · invoice total ${this.fmtMoney(inv.grandTotal)}, paid ${this.fmtMoney(inv.amountPaid)}, outstanding ${this.fmtMoney(outstanding)}.`;
        const amount = document.getElementById('payAmount');
        amount.value = outstanding.toFixed(2);
        amount.max = outstanding.toFixed(2);
        document.getElementById('payAmountHint').innerText = `At most ${this.fmtMoney(outstanding)} (the outstanding balance).`;
        const date = document.getElementById('payDate');
        date.max = this.todayIso();
        date.value = this.todayIso();
        this.openModal('modalInvoicePayment');
        amount.focus();
        amount.select();
    }

    async handleInvoicePaymentSubmit(e) {
        e.preventDefault();
        if (this.paymentInvoiceId == null) return;
        const amount = parseFloat(document.getElementById('payAmount').value);
        const max = parseFloat(document.getElementById('payAmount').max);
        const paymentDate = document.getElementById('payDate').value;
        const reference = document.getElementById('payReference').value.trim();
        const notes = document.getElementById('payNotes').value.trim();
        if (!(amount > 0)) {
            this.showToast('Please enter a payment amount greater than zero.', 'error');
            return;
        }
        if (!isNaN(max) && amount > max + 0.0001) {
            this.showToast(`The payment cannot exceed the outstanding ${this.fmtMoney(max)}.`, 'error');
            return;
        }
        if (paymentDate && paymentDate > this.todayIso()) {
            this.showToast('The payment date cannot be in the future.', 'error');
            return;
        }
        const body = { amount: Math.round(amount * 100) / 100, method: document.getElementById('payMethod').value };
        if (paymentDate) body.paymentDate = paymentDate;
        if (reference) body.reference = reference;
        if (notes) body.notes = notes;

        const btn = document.getElementById('btnInvoicePaymentSubmit');
        if (btn) btn.disabled = true;
        try {
            const inv = await this.api(`/invoices/${Number(this.paymentInvoiceId)}/payments`, { method: 'POST', body: JSON.stringify(body) });
            this.showToast(`Payment of ${this.fmtMoney(body.amount)} recorded on ${inv.invoiceNumber}. Outstanding: ${this.fmtMoney(inv.outstandingAmount)}.`, 'success');
            this.logActivity(`Recorded ${this.paymentMethodLabel(body.method)} payment of ${this.fmtMoney(body.amount)} on ${inv.invoiceNumber}.`, 'success');
            this.closeModal('modalInvoicePayment');
            this.paymentInvoiceId = null;
            this.refreshInvoiceView(inv);
            await this.loadAllData();
        } catch (err) {
        } finally {
            if (btn) btn.disabled = false;
        }
    }

    openCancelInvoiceModal(invoiceId) {
        const shown = this.invoiceView?.invoice;
        const inv = shown && shown.id === invoiceId ? shown : this.invoices.find(i => i.id === invoiceId);
        if (!inv || inv.status !== 'ISSUED') return;
        this.cancelTarget = { kind: 'invoice', id: invoiceId };
        document.getElementById('cancelOrderTitle').innerText = `Cancel Invoice ${inv.invoiceNumber}`;
        document.getElementById('cancelOrderDescription').innerText =
            `Invoice ${inv.invoiceNumber} to ${inv.buyerName || inv.customerCode} for ${this.fmtMoney(inv.grandTotal)} will be cancelled. ` +
            'The invoice number stays used and the invoice remains on record as cancelled. This cannot be undone.';
        document.getElementById('formCancelOrder').reset();
        document.getElementById('cancelReasonCount').innerText = '0';
        this.setCancelModalLabels('Keep Invoice', 'Cancel Invoice', 'e.g. Issued with wrong buyer details');
        this.openModal('modalCancelOrder');
        document.getElementById('cancelReason').focus();
    }

    setCancelModalLabels(keepText, submitText, placeholder) {
        const keep = document.getElementById('btnCancelOrderKeep');
        if (keep) keep.innerText = keepText;
        const submit = document.getElementById('btnCancelOrderSubmit');
        if (submit) submit.innerText = submitText;
        const reason = document.getElementById('cancelReason');
        if (reason) reason.placeholder = placeholder;
    }

    // --- Tax invoice document (the same layout is used by the customer portal, js/portal.js) ---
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

    // --- Helpers ---
    /** Escapes a user- or server-provided value for safe use inside innerHTML. */
    esc(value) {
        return String(value ?? '').replace(/[&<>"']/g, c =>
            ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }

    fmtMoney(value) {
        return `₹${Number(value || 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
    }

    fmtQty(value) {
        return Number(value || 0).toLocaleString('en-IN', { maximumFractionDigits: 4 });
    }

    // --- Order lines: sales and purchase orders are a header plus one line per chemical ---
    /**
     * The lines of a sales or purchase order. Multi-line orders carry them in `lines` (legacy product
     * fields are null); a response without `lines` falls back to its legacy single-product fields.
     */
    orderLines(order) {
        if (!order) return [];
        if (Array.isArray(order.lines) && order.lines.length > 0) return order.lines;
        if (order.productCode == null) return [];
        return [{
            lineNumber: 1,
            productId: order.productId,
            productCode: order.productCode,
            productName: order.productName,
            orderedQuantity: order.orderedQuantity,
            unit: order.unit,
            unitPrice: order.unitPrice,
            lineAmount: order.totalAmount,
            unitCost: order.unitCost,
            lineCost: order.totalCost,
            grossProfit: order.grossProfit,
            fullyReceived: order.status === 'RECEIVED'
        }];
    }

    /** A purchase order line is fully received once nothing is outstanding (it may arrive in several deliveries / lots). */
    isLineReceived(line) {
        if (line.fullyReceived === true) return true;
        if (line.outstandingQuantity != null) return parseFloat(line.outstandingQuantity) <= 0;
        return parseFloat(line.orderedQuantity || 0) > 0
            && parseFloat(line.receivedQuantity || 0) >= parseFloat(line.orderedQuantity || 0);
    }

    /** Chemical column: the product code, or "N chemicals" with the codes in a tooltip. */
    orderChemicalCell(order) {
        const lines = this.orderLines(order);
        if (lines.length === 0) return '<span class="text-muted">—</span>';
        if (lines.length === 1) {
            const l = lines[0];
            return `<span class="badge badge-info"${l.productName ? ` title="${this.esc(l.productName)}"` : ''}>${this.esc(l.productCode)}</span>`;
        }
        const codes = lines.map(l => l.productCode).join(', ');
        return `<span class="badge badge-info" title="${this.esc(codes)}">${lines.length} chemicals</span><small class="line-codes">${this.esc(codes)}</small>`;
    }

    /** Quantity as text: "100 L", a total when all lines share a unit, otherwise each line's quantity. */
    orderQuantityText(order) {
        const lines = this.orderLines(order);
        if (lines.length === 0) return '—';
        if (lines.length === 1) return `${this.fmtQty(lines[0].orderedQuantity)} ${lines[0].unit || ''}`.trim();
        const units = new Set(lines.map(l => l.unit || ''));
        if (units.size === 1) {
            const total = lines.reduce((sum, l) => sum + parseFloat(l.orderedQuantity || 0), 0);
            return `${this.fmtQty(total)} ${lines[0].unit || ''} total`.replace(/\s+/g, ' ');
        }
        return lines.map(l => `${this.fmtQty(l.orderedQuantity)} ${l.unit || ''}`.trim()).join(' + ');
    }

    orderQuantityCell(order) {
        const lines = this.orderLines(order);
        const detail = lines.length > 1
            ? ` title="${this.esc(lines.map(l => `${l.productCode}: ${this.fmtQty(l.orderedQuantity)} ${l.unit || ''}`).join('\n'))}"`
            : '';
        return `<strong${detail}>${this.esc(this.orderQuantityText(order))}</strong>`;
    }

    /** Unit price column: the price of a single-line order; "varies" (per-line prices in the tooltip) otherwise. */
    orderUnitPriceCell(order) {
        const lines = this.orderLines(order);
        if (lines.length === 0) return '<span class="text-muted">—</span>';
        if (lines.length === 1) return `₹${parseFloat(lines[0].unitPrice || 0).toFixed(2)}`;
        const detail = lines.map(l => `${l.productCode}: ₹${parseFloat(l.unitPrice || 0).toFixed(2)}`).join('\n');
        return `<span class="text-muted" title="${this.esc(detail)}">varies</span>`;
    }

    /** Plain-text description for toasts and logs, e.g. "100 L of ACE-01" or "2 chemicals (100 L ACE-01, 5 KG NaOH)". */
    orderSummaryText(order) {
        const lines = this.orderLines(order);
        if (lines.length === 0) return 'no items';
        const item = l => `${this.fmtQty(l.orderedQuantity)} ${l.unit || ''}`.trim();
        if (lines.length === 1) return `${item(lines[0])} of ${lines[0].productCode}`;
        return `${lines.length} chemicals (${lines.map(l => `${item(l)} ${l.productCode}`).join(', ')})`;
    }

    /** Products, customers and suppliers expose `isActive`; anything not explicitly inactive counts as active. */
    isActiveRecord(record) {
        if (!record) return false;
        if (record.isActive != null) return record.isActive !== false;
        return record.active !== false;
    }

    inactiveBadge(record) {
        return this.isActiveRecord(record)
            ? ''
            : '<span class="badge badge-danger" title="Inactive: cannot be used for new orders">Inactive</span>';
    }

    /** Status badge, plus the cancellation reason (tooltip and caption) for cancelled orders. */
    statusCell(order) {
        const badge = this.getStatusBadge(order.status);
        if (order.status !== 'CANCELLED' || !order.cancellationReason) return badge;
        const reason = this.esc(order.cancellationReason);
        return `<span title="Cancelled: ${reason}">${badge}</span><small class="cancel-reason">Reason: ${reason}</small>`;
    }

    showToast(message, type = 'info') {
        const container = document.getElementById('toastContainer');
        if (!container) return;

        const toast = document.createElement('div');
        toast.className = `toast toast-${type}`;
        // Text only: messages can contain user-entered values (codes, names), never render them as HTML.
        const text = document.createElement('span');
        text.textContent = message;
        toast.appendChild(text);
        container.appendChild(toast);

        // Longer messages (e.g. auto-sourcing summaries) stay readable for longer.
        const visibleMs = Math.min(12000, Math.max(4000, String(message).length * 60));
        setTimeout(() => {
            toast.style.opacity = '0';
            setTimeout(() => toast.remove(), 300);
        }, visibleMs);
    }

    logActivity(msg, level = 'info') {
        const container = document.getElementById('activityLogs');
        if (!container) return;

        const now = new Date().toLocaleTimeString();
        const entry = document.createElement('div');
        entry.className = `log-entry log-${level}`;
        // Text only: messages contain server and user-entered values.
        const time = document.createElement('span');
        time.className = 'log-time';
        time.textContent = now;
        const text = document.createElement('span');
        text.className = 'log-msg';
        text.textContent = msg;
        entry.append(time, text);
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
