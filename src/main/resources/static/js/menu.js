document.addEventListener('DOMContentLoaded', function () {
    var modal = document.getElementById('dishModal');
    if (!modal) {
        return;
    }
    var qty = 1;
    var price = 0;

    function el(id) {
        return document.getElementById(id);
    }

    function money(value) {
        return String(Math.round(value * 100) / 100);
    }

    function refresh() {
        var submit = el('dm-submit');
        el('dm-qty').value = qty;
        el('dm-qty-label').textContent = qty;
        submit.textContent = (submit.getAttribute('data-label') || 'Додати') + ' · ' + money(price * qty) + ' грн';
    }

    modal.addEventListener('show.bs.modal', function (event) {
        var card = event.relatedTarget && event.relatedTarget.closest('.dish-card');
        if (!card) {
            return;
        }
        var d = card.dataset;
        qty = 1;
        price = parseFloat(d.price) || 0;

        el('dm-name').textContent = d.name || '';
        el('dm-category').textContent = d.category || '';
        el('dm-desc').textContent = d.description || '';
        el('dm-comp').textContent = d.composition || '—';
        el('dm-form').action = d.addAction;

        var wishes = el('dm-wishes');
        if (wishes) {
            wishes.value = '';
        }

        var img = el('dm-img');
        if (d.image) {
            img.src = d.image;
            img.alt = d.name || '';
            img.classList.remove('d-none');
        } else {
            img.classList.add('d-none');
        }

        var labels = el('dm-labels');
        labels.innerHTML = '';
        (d.labels ? d.labels.split(', ') : []).forEach(function (label) {
            var badge = document.createElement('span');
            badge.className = 'badge text-bg-success';
            badge.textContent = label;
            labels.appendChild(badge);
        });

        el('dm-allergens').textContent = d.allergens || '';
        el('dm-allergens-box').classList.toggle('d-none', !d.allergens);
        el('dm-conflicts').textContent = d.conflicts || '';
        el('dm-conflicts-box').classList.toggle('d-none', !d.conflicts);

        refresh();
    });

    el('dm-minus').addEventListener('click', function () {
        qty = Math.max(1, qty - 1);
        refresh();
    });
    el('dm-plus').addEventListener('click', function () {
        qty = Math.min(20, qty + 1);
        refresh();
    });
});