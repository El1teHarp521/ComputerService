'use strict';
const $=id=>document.getElementById(id), esc=x=>String(x??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const S={token:null,user:null,clients:[],requests:[],users:[],selected:new Set(),page:0,auditPage:0,userPage:0,query:'',last:true,auditLast:true};
const statuses=['NEW','DIAGNOSTICS','IN_PROGRESS','WAITING_PARTS','DONE','CANCELLED'], priorities=['LOW','NORMAL','HIGH','URGENT'], calculatedPriorities=['NOT_APPLICABLE','LOW','MEDIUM','HIGH','CRITICAL'];
const labels={NEW:'Новая',DIAGNOSTICS:'Диагностика',IN_PROGRESS:'В работе',WAITING_PARTS:'Ожидает запчасти',DONE:'Готова',CANCELLED:'Отменена',LOW:'Низкий',NORMAL:'Обычный',HIGH:'Высокий',URGENT:'Срочный',MEDIUM:'Средний',CRITICAL:'Критический',NOT_APPLICABLE:'Не задан',VIEWER:'Наблюдатель',TECHNICIAN:'Мастер',ADMIN:'Администратор'};
const opts=(items,value='')=>items.map(x=>`<option value="${x}" ${x===value?'selected':''}>${esc(labels[x]||x)}</option>`).join('');
const isAdmin=()=>S.user?.roles.includes('ADMIN'), canWrite=()=>isAdmin()||S.user?.roles.includes('TECHNICIAN');
const fieldLabels = {
    fullName: 'ФИО', displayName: 'Имя', phone: 'Телефон', email: 'Email',
    password: 'Пароль', currentPassword: 'Текущий пароль', newPassword: 'Новый пароль',
    temporaryPassword: 'Временный пароль', roles: 'Роли', enabled: 'Активен',
    externalId: 'Номер заявки', clientId: 'Клиент', deviceType: 'Устройство',
    problemDescription: 'Описание', status: 'Статус', priority: 'Приоритет',
    riskLevel: 'Расчётный приоритет', cost: 'Стоимость', warrantyRepair: 'Гарантийный ремонт',
    tags: 'Теги', tag: 'Тег', body: 'Текст заметки', version: 'Версия записи',
    file: 'Файл', mode: 'Режим', action: 'Действие', ids: 'Заявки'
};
function fieldLabel(field) {
    return Object.hasOwn(fieldLabels, field) ? fieldLabels[field] : field;
}
function errorLines(value, field = '') {
    if (typeof value === 'string') {
        return value.split('\n').map(line => line.trim())
            .filter(line => line && !/^(?:validation failed[.!]?|bad request[.!]?|HTTP \d{3}|\[object Object\])$/i.test(line))
            .map(line => field ? fieldLabel(field) + ': ' + line : line);
    }
    if (Array.isArray(value)) return value.flatMap(item => errorLines(item, field));
    if (!value || typeof value !== 'object') return [];
    const key = [value.field, value.property, value.name].find(name => typeof name === 'string' && name) || field;
    const reasons = [value.detail, value.message, value.defaultMessage, value.reason, value.messages]
        .flatMap(reason => errorLines(reason, key));
    if (reasons.length) return reasons;
    return Object.entries(value)
        .filter(([name]) => !['field', 'property', 'name', 'code', 'status', 'trace', 'stackTrace', 'rejectedValue',
            'detail', 'message', 'defaultMessage', 'reason', 'messages'].includes(name))
        .flatMap(([name, reason]) => errorLines(reason, field || name));
}
async function responseError(response) {
    let payload;
    try {
        payload = await response.json();
    } catch {
        // Ответ без JSON: используем понятное сообщение для статуса.
    }
    const details = [payload?.detail, payload?.message, payload?.errors, payload?.fieldErrors, payload?.validationErrors,
        typeof payload === 'string' ? payload : null].flatMap(value => errorLines(value));
    const fallback = {
        400: 'Проверьте введённые данные и повторите попытку.',
        401: 'Войдите в систему или проверьте email и пароль.',
        403: 'Недостаточно прав для операции.',
        404: 'Запись не найдена.',
        409: 'Данные изменились или конфликтуют с существующей записью.',
        413: 'Файл превышает допустимый размер.',
        429: 'Слишком много попыток. Попробуйте позже.'
    };
    return new Error([...new Set(details)].join('\n') || fallback[response.status] || 'Не удалось выполнить операцию. Попробуйте ещё раз.');
}
function showMessage(element, message = '') {
    element.textContent = message;
    element.hidden = !message;
}
function dialogError(element, error) {
    if (element.isConnected && $('dialog').open) {
        showMessage(element, error.message);
        element.scrollIntoView({block: 'nearest'});
    } else {
        toast(error.message, true);
    }
}
function toast(message,error=false){const t=$('toast');t.textContent=message;t.className='toast show'+(error?' error':'');setTimeout(()=>t.className='toast',5000)}
async function refresh(){const r=await fetch('/api/auth/refresh',{method:'POST',credentials:'include',headers:{'Content-Type':'application/json'},body:'{}'});if(!r.ok)return false;const x=await r.json();S.token=x.accessToken;S.user=x.user;return true}
async function api(path,options={},retry=true){const headers=new Headers(options.headers||{});if(S.token)headers.set('Authorization','Bearer '+S.token);if(options.body && !(options.body instanceof FormData))headers.set('Content-Type','application/json');let r=await fetch('/api'+path,{...options,headers,credentials:'include'});if(r.status===401&&retry&&await refresh())return api(path,options,false);if(!r.ok)throw await responseError(r);if(r.status===204)return null;if((r.headers.get('content-type')||'').includes('application/json'))return r.json();return r.blob()}
const send=(path,method,payload)=>api(path,{method,body:JSON.stringify(payload)});
function dialog(html, submit) {
    const modal = $('dialog'), form = $('dialog-form');
    form.onclick = null;
    form.onchange = null;
    modal.oncancel = null;
    form.innerHTML = '<div class="dialog-head"><h3>' + html.title
        + '</h3><button type="button" class="icon-button" id="close-dialog" aria-label="Закрыть">×</button></div>'
        + '<div class="form-message" role="alert" hidden></div>' + html.body;
    const error = form.querySelector('.form-message');
    $('close-dialog').onclick = () => modal.close();
    form.onsubmit = async event => {
        event.preventDefault();
        showMessage(error);
        try {
            await submit(new FormData(form), form, error);
        } catch (failure) {
            dialogError(error, failure);
        }
    };
    if (!modal.open) modal.showModal();
    form.scrollTop = 0;
    return error;
}
function hide(){S.token=null;S.user=null;$('app-view').hidden=true;$('login-view').hidden=false}
async function enter(){if(S.user.passwordChangeRequired){passwordDialog(true);return}$('login-view').hidden=true;$('app-view').hidden=false;$('user').textContent=S.user.displayName+' · '+S.user.roles.map(r=>labels[r]).join(', ');document.querySelectorAll('.admin').forEach(e=>e.hidden=!isAdmin());document.querySelectorAll('.writer').forEach(e=>e.hidden=!canWrite());await loadClients();await loadRequests()}
function passwordDialog(required=false){dialog({title:required?'Установка постоянного пароля':'Смена пароля',body:`${required?'':'<label>Текущий пароль<input name="current" type="password" required></label>'}<label>Новый пароль<input name="next" type="password" required minlength="12" maxlength="128"></label><label>Повторите пароль<input name="repeat" type="password" required></label><p>Не менее 12 символов: буквы в обоих регистрах, цифра и специальный символ.</p><button class="primary">Сохранить</button>`},async d=>{if(d.get('next')!==d.get('repeat'))throw Error('Пароли не совпадают');await send('/auth/'+(required?'change-initial-password':'change-password'),'POST',required?{newPassword:d.get('next')}:{currentPassword:d.get('current'),newPassword:d.get('next')});$('dialog').close();if(required&&await refresh())await enter();else{hide();toast('Пароль изменён. Войдите снова.')}});if(required){$('close-dialog').hidden=true;$('dialog').oncancel=preventCancel}}
function preventCancel(e){e.preventDefault()}
function makeQuery(){const d=new FormData($('filters'));const parts=[];const text=String(d.get('text')||'').trim();if(text)parts.push(text);for(const k of ['clientId','status','warrantyRepair','riskLevel','tag','archived','minCost','maxCost']){const v=String(d.get(k)||'').trim();if(v)parts.push(k+':'+(v.includes(' ')?'"'+v.replace(/["\\]/g,'')+'"':v))}return parts.join(' ')}
async function loadRequests(page=S.page){S.query=makeQuery();const d=new FormData($('filters'));const p=await api('/requests?'+new URLSearchParams({q:S.query,page:String(page),size:d.get('size'),sort:d.get('sort')}));S.requests=p.content;S.page=p.page;S.last=p.last;S.selected.clear();$('page').textContent=`Страница ${p.page+1} из ${Math.max(1,p.totalPages)} · всего ${p.totalElements}`;$('prev').disabled=p.first;$('next').disabled=p.last;$('request-body').innerHTML=p.content.map(x=>`<tr><td>${canWrite()?`<input type="checkbox" data-select="${x.id}">`:''}</td><td>${esc(x.externalId)}</td><td>${esc(x.clientName)}</td><td>${esc(x.deviceType)}</td><td>${esc(labels[x.status])}</td><td>${esc(x.cost)}</td><td>${x.warrantyRepair?'Да':'Нет'}</td><td>${esc(labels[x.riskLevel])}</td><td>${esc([...x.tags].join(', '))}</td><td><div class="actions"><button data-action="view" data-id="${x.id}">Просмотр</button>${canWrite()?`<button data-action="edit" data-id="${x.id}" ${x.archived?'disabled':''}>Изменить</button><button data-action="notes" data-id="${x.id}">Заметки</button><button data-action="${x.archived?'restore':'archive'}" data-id="${x.id}">${x.archived?'Восстановить':'В архив'}</button>`:''}${isAdmin()&&x.archived?`<button data-action="delete" data-id="${x.id}">Удалить</button>`:''}</div></td></tr>`).join('')}
async function loadClients(){S.clients=await api('/clients?activeOnly=false');const filter=$('filter-client'),selected=filter.value;filter.innerHTML='<option value="">Все</option>'+S.clients.map(c=>`<option value="${c.id}">${esc(c.fullName)}${c.active?'':' (неактивен)'}</option>`).join('');filter.value=selected;renderClients()}
function renderClients(){$('client-body').innerHTML=S.clients.filter(c=>!$('active-only').checked||c.active).map(c=>`<tr><td>${esc(c.fullName)}</td><td>${esc(c.phone)}</td><td>${esc(c.email||'—')} ${c.emailConfirmed?'✓':''}</td><td>${c.active?'Да':'Нет'}</td><td>${isAdmin()?`<button data-client="edit" data-id="${c.id}">Изменить</button> <button data-client="active" data-id="${c.id}">${c.active?'Отключить':'Включить'}</button> ${c.email?`<button data-client="confirm" data-id="${c.id}">${c.emailConfirmed?'Снять подтверждение':'Подтвердить email'}</button>`:''} <button class="danger-outline" data-client="delete" data-id="${c.id}">Удалить</button>`:''}</td></tr>`).join('')}
function requestForm(x,view=false){const clients=S.clients.filter(c=>c.active||c.id===x?.clientId);dialog({title:view?'Заявка':x?'Изменение заявки':'Новая заявка',body:`<label>Номер<input name="externalId" required maxlength="32" value="${esc(x?.externalId||'')}" ${x?'readonly':''} placeholder="REQ-2026-0001"></label><label>Клиент<select name="clientId" required>${clients.map(c=>`<option value="${c.id}" ${c.id===x?.clientId?'selected':''}>${esc(c.fullName)}${c.active?'':' (неактивен)'}</option>`).join('')}</select></label><label>Устройство<input name="deviceType" required maxlength="50" value="${esc(x?.deviceType||'')}"></label><label>Описание<textarea name="problemDescription" required maxlength="1000">${esc(x?.problemDescription||'')}</textarea></label><label>Статус<select name="status">${opts(statuses,x?.status||'NEW')}</select></label><label>Приоритет<select name="priority">${opts(priorities,x?.priority||'NORMAL')}</select></label><label>Стоимость<input name="cost" type="number" min="0" max="99999999.99" step="0.01" required value="${x?.cost??0}"></label><label class="inline"><input name="warrantyRepair" type="checkbox" ${x?.warrantyRepair?'checked':''}> Гарантийный ремонт</label><label>Теги через запятую<input name="tags" value="${esc(x?.tags?.join(', ')||'')}"></label>${x?`<p>Расчётный приоритет: ${esc(labels[x.riskLevel])}; версия: ${x.version}</p>`:''}${view?'':'<button class="primary">Сохранить</button>'}`},async d=>{await send(x?'/requests/'+x.id:'/requests',x?'PUT':'POST',{externalId:d.get('externalId'),clientId:d.get('clientId'),deviceType:d.get('deviceType'),problemDescription:d.get('problemDescription'),status:d.get('status'),priority:d.get('priority'),cost:Number(d.get('cost')),warrantyRepair:d.has('warrantyRepair'),tags:String(d.get('tags')).split(',').map(s=>s.trim()).filter(Boolean),version:x?.version??null});$('dialog').close();await loadRequests();toast('Заявка сохранена')});if(view)$('dialog-form').querySelectorAll('input,select,textarea').forEach(e=>e.disabled=true)}
function clientForm(c){dialog({title:c?'Изменение клиента':'Новый клиент',body:`<label>ФИО<input name="fullName" required maxlength="150" value="${esc(c?.fullName||'')}"></label><label>Телефон<input name="phone" required maxlength="40" value="${esc(c?.phone||'')}"></label><label>Email<input name="email" type="email" maxlength="100" value="${esc(c?.email||'')}"></label><button class="primary">Сохранить</button>`},async d=>{await send(c?'/clients/'+c.id:'/clients',c?'PUT':'POST',{fullName:d.get('fullName'),phone:d.get('phone'),email:d.get('email')||null,version:c?.version??null});$('dialog').close();await loadClients();toast('Клиент сохранён')})}
async function notes(id) {
    const path = '/requests/' + id + '/notes';
    const list = await api(path);
    const entries = list.map(note => `<article class="note"><p>${note.pinned ? '📌 ' : ''}${esc(note.authorName)} · ${esc(note.createdAt)}</p>
        <p>${esc(note.body)}</p><button type="button" data-note="${note.id}">Изменить</button>
        <button type="button" data-note-delete="${note.id}">Удалить</button></article>`).join('') || 'Нет заметок';
    function noteForm(note) {
        const error = dialog({
            title: note ? 'Изменение заметки' : 'Заметки',
            body: `${note ? '' : '<div>' + entries + '</div>'}
                <label>${note ? 'Текст заметки' : 'Новая заметка'}<textarea name="body" required maxlength="4000">${esc(note?.body)}</textarea></label>
                <label class="inline"><input name="pinned" type="checkbox" ${note?.pinned ? 'checked' : ''}> Закрепить</label>
                <button class="primary">${note ? 'Сохранить' : 'Добавить'}</button>`
        }, async data => {
            await send(note ? path + '/' + note.id : path, note ? 'PUT' : 'POST',
                {body: data.get('body'), pinned: data.has('pinned'), version: note?.version ?? null});
            await notes(id);
        });
        if (note) return;
        $('dialog-form').onclick = async event => {
            const edit = event.target.dataset.note;
            const remove = event.target.dataset.noteDelete;
            if (edit) return noteForm(list.find(item => item.id === edit));
            if (!remove || !confirm('Удалить заметку?')) return;
            showMessage(error);
            try {
                await api(path + '/' + remove, {method: 'DELETE'});
                await notes(id);
            } catch (failure) {
                dialogError(error, failure);
            }
        };
    }
    noteForm();
}
async function analytics(){const a=await api('/analytics/summary');$('metrics').innerHTML=[['Всего',a.total],['Активные',a.active],['В архиве',a.archived],['Гарантийные',a.warrantyCount],['Средняя стоимость',a.averageCost??'—']].map(([k,v])=>`<article class="card"><h3>${esc(k)}</h3><strong>${esc(v)}</strong></article>`).join('');$('charts').innerHTML=[['По клиентам',a.byClient,'clientName'],['По статусам',a.byStatus,'status'],['По приоритету',a.byRisk,'riskLevel']].map(([title,arr,key])=>`<article class="card"><h3>${title}</h3>${arr.map(x=>`<p>${esc(labels[x[key]]||x[key])}: ${x.count}</p>`).join('')}</article>`).join('')}
async function loadUsers(page=S.userPage){const p=await api('/admin/users?'+new URLSearchParams({page:String(page),size:'25',sort:'email,asc'}));S.userPage=p.page;$('users-prev').disabled=p.first;$('users-next').disabled=p.last;$('users-page').textContent=`Страница ${p.page+1} из ${Math.max(1,p.totalPages)}`;S.users=p.content;$('user-body').innerHTML=p.content.map(u=>`<tr><td>${esc(u.email)}</td><td>${esc(u.displayName)}</td><td>${esc(u.roles.map(r=>labels[r]).join(', '))}</td><td>${u.enabled?'Да':'Нет'}</td><td><button data-user="edit" data-id="${u.id}">Изменить</button> <button data-user="reset" data-id="${u.id}">Сбросить пароль</button></td></tr>`).join('')}
function userForm(u){dialog({title:u?'Изменение пользователя':'Новый пользователь',body:`${u?`<p>${esc(u.email)}</p>`:'<label>Email<input name="email" type="email" required></label>'}<label>Имя<input name="displayName" required maxlength="160" value="${esc(u?.displayName||'')}"></label>${u?'':'<label>Временный пароль<input name="temporaryPassword" type="password" required minlength="12"></label>'}<fieldset><legend>Роли</legend>${['VIEWER','TECHNICIAN','ADMIN'].map(r=>`<label class="inline"><input type="checkbox" name="roles" value="${r}" ${u?.roles.includes(r)||(!u&&r==='VIEWER')?'checked':''}> ${labels[r]}</label>`).join('')}</fieldset>${u?`<label class="inline"><input name="enabled" type="checkbox" ${u.enabled?'checked':''}> Активен</label>`:''}<button class="primary">Сохранить</button>`},async d=>{const payload={displayName:d.get('displayName'),roles:d.getAll('roles'),...(u?{enabled:d.has('enabled'),version:u.version}:{email:d.get('email'),temporaryPassword:d.get('temporaryPassword')})};await send(u?'/admin/users/'+u.id:'/admin/users',u?'PUT':'POST',payload);$('dialog').close();await loadUsers();toast('Пользователь сохранён')})}
async function audit(page=0){const p=await api('/admin/audit?'+new URLSearchParams({q:new FormData($('audit-filter')).get('q'),page:String(page),size:'25',sort:'occurred,desc'}));S.auditPage=p.page;S.auditLast=p.last;$('audit-prev').disabled=p.first;$('audit-next').disabled=p.last;$('audit-page').textContent=`Страница ${p.page+1} из ${Math.max(1,p.totalPages)}`;$('audit-body').innerHTML=p.content.map(x=>`<tr><td>${esc(x.occurredAt)}</td><td>${esc(x.actorEmail||'Система')}</td><td>${esc(x.eventType)}</td><td>${esc(x.summary)}</td><td>${esc(x.correlationId)}</td></tr>`).join('')}
function importDialog() {
    function showImportResult(result, summary) {
        $('import-result').textContent = summary;
        showMessage($('import-issues'), result.issues.map(issue => {
            const field = issue.field === 'row' ? '' : ', ' + fieldLabel(issue.field);
            return 'Строка ' + issue.row + field + ': ' + issue.message;
        }).join('\n'));
    }
    dialog({
        title: 'Импорт CSV',
        body: `<label>Файл<input type="file" name="file" accept=".csv,text/csv" required></label>
            <label>Режим<select name="mode"><option value="CREATE_ONLY">Только новые</option><option value="UPSERT_BY_EXTERNAL_ID">Создать или обновить</option></select></label>
            <div class="actions"><button class="primary">Проверить</button> <button type="button" id="apply" disabled>Применить</button></div>
            <div id="import-result" role="status"></div><div id="import-issues" class="form-message" role="alert" hidden></div>`
    }, async (data, form, error) => {
        const file = form.elements.file.files[0], mode = data.get('mode');
        const apply = $('apply'), body = new FormData();
        body.append('file', file);
        apply.disabled = true;
        const result = await api('/requests/import/preview?mode=' + encodeURIComponent(mode), {method: 'POST', body});
        if (!apply.isConnected || !$('dialog').open) return;
        showImportResult(result, `Строк: ${result.totalRows}. Готовы к импорту: ${result.validRows}. С ошибками: ${result.invalidRows}.`);
        apply.disabled = form.elements.file.files[0] !== file || form.elements.mode.value !== mode;
        apply.onclick = async () => {
            showMessage(error);
            apply.disabled = true;
            try {
                const saved = await api('/requests/import/apply?mode=' + encodeURIComponent(mode), {method: 'POST', body});
                if (apply.isConnected && $('dialog').open) {
                    showImportResult(saved, `Создано: ${saved.created}. Обновлено: ${saved.updated}. Пропущено: ${saved.skipped}.`);
                }
                await loadRequests();
            } catch (failure) {
                dialogError(error, failure);
                apply.disabled = form.elements.file?.files[0] !== file || form.elements.mode?.value !== mode;
            }
        };
    });
    $('dialog-form').onchange = () => {
        $('apply').disabled = true;
        $('import-result').textContent = '';
        showMessage($('import-issues'));
    };
}
async function bulk(){if(!S.selected.size)throw Error('Выберите заявки');dialog({title:'Массовая операция',body:`<label>Действие<select name="action"><option value="ARCHIVE">В архив</option><option value="RESTORE">Восстановить</option><option value="SET_STATUS">Сменить статус</option><option value="ADD_TAG">Добавить тег</option><option value="REMOVE_TAG">Удалить тег</option></select></label><label>Статус<select name="status">${opts(statuses)}</select></label><label>Тег<input name="tag"></label><button class="primary">Выполнить</button>`},async d=>{const a=d.get('action');const result=await send('/requests/bulk','POST',{ids:[...S.selected],action:a,status:a==='SET_STATUS'?d.get('status'):null,tag:a.endsWith('TAG')?d.get('tag'):null});$('dialog').close();await loadRequests();alert(`Выполнено: ${result.succeeded} из ${result.requested}\n${result.failures.map(x=>x.id+': '+x.message).join('\n')}`)})}
async function execute(fn){try{await fn()}catch(e){toast(e.message,true)}}
document.querySelectorAll('.statuses').forEach(e=>e.insertAdjacentHTML('beforeend',opts(statuses)));$('filter-risk').insertAdjacentHTML('beforeend',opts(calculatedPriorities));
$('login').onsubmit = async event => {
    event.preventDefault();
    const error = $('login-error');
    showMessage(error);
    try {
        const data = new FormData(event.target);
        const response = await fetch('/api/auth/login', {
            method: 'POST', credentials: 'include', headers: {'Content-Type': 'application/json'},
            body: JSON.stringify({email: data.get('email'), password: data.get('password'), clientType: 'WEB'})
        });
        if (!response.ok) throw await responseError(response);
        const auth = await response.json();
        S.token = auth.accessToken;
        S.user = auth.user;
        event.target.password.value = '';
        await enter();
    } catch (failure) {
        if ($('login-view').hidden) toast(failure.message, true);
        else showMessage(error, failure.message);
    }
};
$('logout').onclick=()=>execute(async()=>{await api('/auth/logout',{method:'POST',body:'{}'});hide()});$('password').onclick=()=>passwordDialog();
$('nav').onclick=e=>execute(async()=>{const b=e.target.closest('[data-tab]');if(!b)return;document.querySelectorAll('.tab').forEach(x=>x.classList.toggle('active',x.id===b.dataset.tab));document.querySelectorAll('#nav button').forEach(x=>x.classList.toggle('active',x===b));$('title').textContent=b.textContent;if(b.dataset.tab==='clients')await loadClients();if(b.dataset.tab==='analytics')await Promise.all([analytics(),loadForecast()]);if(b.dataset.tab==='users')await loadUsers();if(b.dataset.tab==='audit')await audit()});
$('filters').onsubmit=e=>{e.preventDefault();execute(()=>loadRequests(0))};$('prev').onclick=()=>execute(()=>loadRequests(S.page-1));$('next').onclick=()=>execute(()=>loadRequests(S.page+1));$('new-request').onclick=()=>requestForm(null);$('new-client').onclick=()=>clientForm(null);$('active-only').onchange=renderClients;$('new-user').onclick=()=>userForm(null);$('bulk').onclick=()=>execute(bulk);$('import').onclick=importDialog;
$('export').onclick=()=>execute(async()=>{const blob=await api('/requests/export?'+new URLSearchParams({q:makeQuery()}));const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download='repair-requests.csv';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000)});
$('request-body').onchange=e=>{if(e.target.dataset.select){e.target.checked?S.selected.add(e.target.dataset.select):S.selected.delete(e.target.dataset.select)}};
$('request-body').onclick=e=>execute(async()=>{const b=e.target.closest('[data-action]');if(!b)return;const x=S.requests.find(x=>x.id===b.dataset.id),a=b.dataset.action;if(a==='view'||a==='edit')return requestForm(x,a==='view');if(a==='notes')return notes(x.id);if(a==='archive'&&confirm('Переместить заявку в архив?'))await api('/requests/'+x.id,{method:'DELETE'});if(a==='restore')await api('/requests/'+x.id+'/restore',{method:'POST'});if(a==='delete'&&confirm('Удалить заявку без возможности восстановления?'))await api('/requests/'+x.id+'/permanent',{method:'DELETE',headers:{'X-Confirm-Delete':'PERMANENTLY_DELETE'}});await loadRequests()});
$('client-body').onclick = event => execute(async () => {
    const button = event.target.closest('[data-client]');
    if (!button || !isAdmin()) return;
    const client = S.clients.find(item => item.id === button.dataset.id);
    const action = button.dataset.client;
    const error = $('client-error');
    showMessage(error);
    if (action === 'edit') return clientForm(client);
    if (action === 'delete') {
        if (!confirm('Удалить клиента «' + client.fullName + '»?')) return;
        button.disabled = true;
        try {
            await api('/clients/' + client.id, {method: 'DELETE'});
            await loadClients();
            toast('Клиент удалён');
        } catch (failure) {
            showMessage(error, failure.message);
            error.scrollIntoView({block: 'nearest'});
        } finally {
            button.disabled = false;
        }
        return;
    }
    const active = action === 'active';
    const query = new URLSearchParams(active ? {active: !client.active} : {confirmed: !client.emailConfirmed});
    query.set('version', client.version);
    await api('/clients/' + client.id + '/' + (active ? 'active' : 'email-confirmed') + '?' + query, {method: 'PATCH'});
    await loadClients();
});
$('user-body').onclick = event => {
    const button = event.target.closest('[data-user]');
    if (!button) return;
    const user = S.users.find(item => item.id === button.dataset.id);
    if (button.dataset.user === 'edit') return userForm(user);
    dialog({title: 'Сброс пароля', body: '<label>Временный пароль<input name="temporaryPassword" type="password" required minlength="12" maxlength="128"></label><button class="primary">Сбросить</button>'},
        async data => {
            await send('/admin/users/' + user.id + '/reset-password', 'POST', {temporaryPassword: data.get('temporaryPassword')});
            $('dialog').close();
            toast('Пароль сброшен');
        });
};
$('users-prev').onclick=()=>execute(()=>loadUsers(S.userPage-1));$('users-next').onclick=()=>execute(()=>loadUsers(S.userPage+1));
$('audit-filter').onsubmit=e=>{e.preventDefault();execute(()=>audit(0))};$('audit-prev').onclick=()=>execute(()=>audit(S.auditPage-1));$('audit-next').onclick=()=>execute(()=>audit(S.auditPage+1));
execute(async()=>{if(await refresh())await enter()});

const forecastNumber = new Intl.NumberFormat('ru', {maximumFractionDigits: 2});
const forecastDate = new Intl.DateTimeFormat('ru', {weekday: 'short', day: 'numeric', month: 'short', timeZone: 'UTC'});
let forecastRequest = 0;

async function loadForecast(retrain = false) {
    const request = ++forecastRequest;
    const days = $('forecast-days');
    const button = $('forecast-retrain');
    $('forecast-result').hidden = true;
    $('forecast-status').textContent = retrain ? 'Нейросеть обучается…' : 'Расчёт прогноза…';
    days.disabled = button.disabled = true;
    try {
        if (retrain) await api('/analytics/forecast/retrain', {method: 'POST'});
        const data = await api('/analytics/forecast?days=' + days.value);
        if (request !== forecastRequest) return;
        const info = data.modelInfo;
        $('forecast-load').textContent = forecastNumber.format(data.averageWorkloadPercent) + ' %';
        $('forecast-count').textContent = forecastNumber.format(data.averagePredictedRequests);
        $('forecast-model').textContent = 'Обучена · ' + info.epochs + ' эпох · MSE ' +
            info.trainLoss.toPrecision(3) + ' · ' + info.samplesCount + ' дней обучения';
        $('forecast-status').textContent = 'Последнее обучение ' + new Date(info.trainedAt).toLocaleString('ru');
        const series = [...data.history.map(p => [p.date, p.workloadPercent, 'history']),
                        ...data.forecast.map(p => [p.date, p.predictedWorkloadPercent, 'prediction'])];
        $('forecast-plot').replaceChildren(...series.map(([date, value, kind]) => {
            const bar = document.createElement('div');
            const load = Math.min(100, Math.max(0, value));
            const label = forecastDate.format(new Date(date));
            bar.className = 'forecast-bar ' + kind;
            bar.style.setProperty('--load-height', load + '%');
            bar.title = label + ' · ' + forecastNumber.format(value) + ' %';
            bar.setAttribute('role', 'meter');
            bar.setAttribute('aria-label', label);
            bar.setAttribute('aria-valuemin', '0');
            bar.setAttribute('aria-valuemax', '100');
            bar.setAttribute('aria-valuenow', load);
            return bar;
        }));
        // Show only the endpoints on the axis, leaving every date on its bar.
        $('forecast-axis').replaceChildren(...series.filter((_, index) =>
            index === 0 || index === series.length - 1).map(([date]) => {
            const label = document.createElement('span');
            label.textContent = forecastDate.format(new Date(date));
            return label;
        }));
        $('forecast-rows').innerHTML = data.forecast.map(p => `<tr>
            <td>${esc(forecastDate.format(new Date(p.date)))}</td>
            <td>${esc(forecastNumber.format(p.predictedWorkloadPercent))} %</td>
            <td>${esc(p.predictedRequests)}</td>
            <td><span class="load-${esc(p.level)}">${esc(labels[p.level])}</span></td></tr>`).join('');
        $('forecast-result').hidden = false;
    } catch (error) {
        if (request === forecastRequest) $('forecast-status').textContent = 'Не удалось получить прогноз. ' + error.message;
    } finally {
        if (request === forecastRequest) days.disabled = button.disabled = false;
    }
}
$('forecast-days').onchange = () => loadForecast();
$('forecast-retrain').onclick = () => loadForecast(true);
