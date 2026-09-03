const state = { stock: null, requestId: null, pollTimer: null };
const $ = (selector) => document.querySelector(selector);

function updateClock() {
    $('#clock').textContent = new Intl.DateTimeFormat('zh-CN', {
        hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false
    }).format(new Date());
}

async function api(url, options = {}) {
    const response = await fetch(url, {
        headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
        ...options
    });
    const body = await response.json().catch(() => null);
    if (!response.ok || !body || body.code !== 200) {
        throw new Error(body?.message || body?.data || `请求失败（${response.status}）`);
    }
    return body.data;
}

async function loadStock(silent = false) {
    try {
        const stocks = await api('/api/stocks');
        if (!stocks.length) throw new Error('数据库中暂无商品');
        state.stock = stocks[0];
        const available = Math.max(0, state.stock.count - state.stock.sale);
        $('#productName').textContent = state.stock.name;
        $('#availableStock').textContent = available;
        $('#totalStock').textContent = state.stock.count;
        $('#soldStock').textContent = state.stock.sale;
        $('#stockVersion').textContent = `v${state.stock.version}`;
        $('#stockProgress').style.width = `${state.stock.count ? available / state.stock.count * 100 : 0}%`;
        $('#systemState').classList.add('online');
        $('#systemState').lastChild.textContent = ' 所有服务正常';
        if (!silent) addEvent('库存同步', `当前可售库存 ${available} 件`, 'READY');
    } catch (error) {
        $('#systemState').classList.remove('online');
        $('#systemState').lastChild.textContent = ' 服务连接失败';
        showToast(error.message, true);
    }
}

function addEvent(title, detail, status = 'INFO') {
    const list = $('#eventList');
    list.querySelector('.empty-event')?.remove();
    const item = document.createElement('li');
    const time = new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false }).format(new Date());
    item.innerHTML = `<time>${time}</time><span><strong>${escapeHtml(title)}</strong> · ${escapeHtml(detail)}</span><b>${escapeHtml(status)}</b>`;
    list.prepend(item);
}

async function loadRecentOrders(silent = false) {
    try {
        const orders = await api('/api/seckill/orders/recent?limit=30');
        const list = $('#eventList');
        if (!orders.length) {
            list.innerHTML = '<li class="empty-event">还没有成功订单，发起一次抢购试试。</li>';
            return;
        }
        list.innerHTML = orders.map(order => {
            const time = new Intl.DateTimeFormat('zh-CN', {
                hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false
            }).format(new Date(order.createTime));
            const requestId = escapeHtml(order.requestId);
            const detail = `用户 ${order.userId} 成功购买 ${order.num} 件 · 订单 ${requestId}`;
            return `<li><time>${time}</time><span><strong>${escapeHtml(order.name)}</strong> · ${escapeHtml(detail)}</span><b>SUCCESS</b></li>`;
        }).join('');
    } catch (error) {
        if (!silent) showToast(`订单记录读取失败：${error.message}`, true);
    }
}

function escapeHtml(value) {
    const span = document.createElement('span');
    span.textContent = String(value);
    return span.innerHTML;
}

function showToast(message, error = false) {
    const toast = $('#toast');
    toast.textContent = message;
    toast.className = `toast show${error ? ' error' : ''}`;
    clearTimeout(showToast.timer);
    showToast.timer = setTimeout(() => toast.className = 'toast', 3000);
}

async function runSeckill(event) {
    event.preventDefault();
    if (!state.stock) return showToast('商品尚未加载', true);
    const button = $('#seckillButton');
    const userId = Number($('#userId').value);
    const num = Number($('#quantity').value);
    button.disabled = true;
    button.querySelector('span').textContent = '正在处理请求…';
    clearInterval(state.pollTimer);
    try {
        addEvent('请求验证', `用户 ${userId} 获取商品 ${state.stock.id} 的凭证`, 'TOKEN');
        const token = await api(`/api/seckill/tokens?sid=${state.stock.id}&userId=${userId}`, { method: 'POST' });

        const requestId = await api('/api/seckill/orders', {
            method: 'POST',
            body: JSON.stringify({ sid: state.stock.id, num, userId, verifyHash: token })
        });
        state.requestId = requestId;
        addEvent('库存预扣', `请求 ${requestId} 已进入异步队列`, 'WAIT');
        await loadStock(true);
        pollOrder(requestId, userId);
    } catch (error) {
        addEvent('请求失败', error.message, 'ERROR');
        showToast(error.message, true);
        resetButton();
    }
}

function pollOrder(requestId, userId) {
    let attempts = 0;
    const check = async () => {
        attempts += 1;
        try {
            const result = await api(`/api/seckill/orders/${requestId}?userId=${userId}`);
            if (result.status === 'SUCCESS') {
                clearInterval(state.pollTimer);
                addEvent('订单完成', `订单 ${requestId} 已写入 MySQL`, 'SUCCESS');
                showToast('抢购成功，订单已经创建');
                await loadStock(true);
                await loadRecentOrders(true);
                resetButton();
            } else if (result.status === 'FAIL') {
                throw new Error('订单处理失败，Redis 库存已自动回补');
            } else {
                buttonStatus('订单处理中…');
            }
        } catch (error) {
            clearInterval(state.pollTimer);
            addEvent('订单失败', error.message, 'FAIL');
            showToast(error.message, true);
            await loadStock(true);
            resetButton();
        }
        if (attempts >= 20) {
            clearInterval(state.pollTimer);
            showToast('订单仍在处理中，可稍后刷新查看');
            resetButton();
        }
    };
    check();
    state.pollTimer = setInterval(check, 700);
}

function resetButton() {
    const button = $('#seckillButton');
    button.disabled = false;
    button.querySelector('span').textContent = '立即抢购';
}

function buttonStatus(text) {
    $('#seckillButton').querySelector('span').textContent = text;
}

async function adjustStock(operation) {
    if (!state.stock) return;
    try {
        await api(`/api/stocks/${state.stock.id}/inventory?count=10&operation=${operation}`, { method: 'POST' });
        addEvent('库存调整', `${operation > 0 ? '增加' : '减少'} 10 件库存`, 'UPDATED');
        await loadStock(true);
        showToast('库存已更新');
    } catch (error) {
        showToast(error.message, true);
    }
}

$('#seckillForm').addEventListener('submit', runSeckill);
$('#refreshButton').addEventListener('click', () => loadStock());
$('#refreshOrders').addEventListener('click', () => loadRecentOrders());
$('#minusButton').addEventListener('click', () => $('#quantity').value = Math.max(1, Number($('#quantity').value) - 1));
$('#plusButton').addEventListener('click', () => $('#quantity').value = Math.min(99, Number($('#quantity').value) + 1));
document.querySelectorAll('[data-stock-operation]').forEach(button => button.addEventListener('click', () => adjustStock(Number(button.dataset.stockOperation))));

updateClock();
setInterval(updateClock, 1000);
loadStock();
loadRecentOrders();
setInterval(() => loadRecentOrders(true), 2000);
