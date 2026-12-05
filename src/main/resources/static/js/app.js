// ЛР 8, задания 7 и доп.: STOMP поверх WebSocket (/ws). Подключается только после входа.
(function () {
    'use strict';

    /** Всплывающее сообщение в правом нижнем углу (доп. задание). */
    function toast(text) {
        const box = document.getElementById('toasts');
        if (!box) {
            return;
        }
        // уведомления в DOM-текст (textContent) — без интерпретации HTML
        const item = document.createElement('div');
        item.className = 'toast';
        item.setAttribute('role', 'status');
        item.textContent = text;
        box.appendChild(item);
        setTimeout(() => item.remove(), 10000);
    }

    /** Контейнер сообщений есть только у читателя — для остальных создаём при первой ошибке. */
    function toastBox() {
        let box = document.getElementById('toasts');
        if (!box) {
            box = document.createElement('div');
            box.id = 'toasts';
            document.body.appendChild(box);
        }
        return box;
    }

    // после /critique: истекла сессия — запрос HTMX пришёл на /login; переходим туда целиком,
    // а не вставляем форму входа в таблицу
    document.addEventListener('htmx:beforeSwap', event => {
        if (event.detail.xhr.responseURL && new URL(event.detail.xhr.responseURL).pathname === '/login') {
            event.detail.shouldSwap = false;
            location.href = '/login';
        }
    });
    // 4xx/5xx HTMX не вставляет — без этого кнопка «молча» ничего не делала
    document.addEventListener('htmx:responseError', event => {
        const status = event.detail.xhr.status;
        toastBox();
        toast(status === 403 ? 'Нет прав или устарела страница — обновите её' : 'Ошибка ' + status + ': операция не выполнена');
    });

    document.addEventListener('DOMContentLoaded', () => {
        const loansTable = document.getElementById('loans-table');
        const notifications = document.querySelector('#toasts[data-notify]');
        if (!window.StompJs || (!loansTable && !notifications)) {
            return;
        }
        const protocol = location.protocol === 'https:' ? 'wss' : 'ws';
        // CSRF-токен в кадре CONNECT: его требует @EnableWebSocketSecurity (WebSocketSecurityConfig)
        const csrfHeader = document.querySelector('meta[name="_csrf_header"]');
        const csrfToken = document.querySelector('meta[name="_csrf"]');
        const connectHeaders = csrfHeader && csrfToken ? {[csrfHeader.content]: csrfToken.content} : {};
        const client = new StompJs.Client({
            brokerURL: `${protocol}://${location.host}/ws`,
            connectHeaders: connectHeaders,
            reconnectDelay: 5000
        });
        client.onConnect = () => {
            // задание 7: чужая выдача/возврат — перечитываем только таблицу
            if (loansTable) {
                client.subscribe('/topic/loans', () =>
                    htmx.ajax('GET', '/loans/table', {target: '#loans-table', swap: 'outerHTML'}));
            }
            // доп. задание: личная очередь читателя (/user/queue/... — только его сессиям)
            if (notifications) {
                client.subscribe('/user/queue/notifications', message => toast(JSON.parse(message.body).text));
            }
        };
        client.activate();
    });
})();
