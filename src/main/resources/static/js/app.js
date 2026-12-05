// ЛР 8, задания 7 и доп.: STOMP поверх WebSocket (/ws). Подключается только после входа.
(function () {
    'use strict';

    /** Всплывающее сообщение в правом нижнем углу (доп. задание). */
    function toast(text) {
        const box = document.getElementById('toasts');
        if (!box) {
            return;
        }
        const item = document.createElement('div');
        item.className = 'toast';
        item.setAttribute('role', 'status');
        item.textContent = text;
        box.appendChild(item);
        setTimeout(() => item.remove(), 10000);
    }

    document.addEventListener('DOMContentLoaded', () => {
        const loansTable = document.getElementById('loans-table');
        const notifications = document.querySelector('#toasts[data-notify]');
        if (!window.StompJs || (!loansTable && !notifications)) {
            return;
        }
        const protocol = location.protocol === 'https:' ? 'wss' : 'ws';
        const client = new StompJs.Client({
            brokerURL: `${protocol}://${location.host}/ws`,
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
