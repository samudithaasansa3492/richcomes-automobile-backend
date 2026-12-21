#!/usr/bin/env python3
"""Exercise the fresh synthetic scenario through signed JWT HTTP, never a hosted database."""
import sys, json, uuid, urllib.request, urllib.error
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo
from decimal import Decimal
BASE='http://127.0.0.1:18081'
opener=urllib.request.build_opener(urllib.request.ProxyHandler({}))
token=None
def api(path, method='GET', data=None, status=200, key=None):
    headers={'Accept':'application/json'}
    if token: headers['Authorization']='Bearer '+token
    if data is not None: headers['Content-Type']='application/json'
    if key: headers['Idempotency-Key']=key
    req=urllib.request.Request(BASE+path, None if data is None else json.dumps(data).encode(), headers, method=method)
    try:
        with opener.open(req,timeout=30) as res: code=res.status; raw=res.read()
    except urllib.error.HTTPError as e: code=e.code; raw=e.read()
    if code not in ((status,) if isinstance(status,int) else status):
        raise AssertionError(f'{method} {path}: expected {status}, received {code}: {raw[:800].decode(errors="replace")}')
    return json.loads(raw) if raw and 200 <= code < 300 else None
def rows(x): return x if isinstance(x,list) else x['content']
def find(path,field,value): return next(x for x in rows(api(path)) if x.get(field)==value)
def money(v): return Decimal(str(v))
passwords=[sys.stdin.readline().rstrip('\n') for _ in range(3)]
if not all(passwords): raise SystemExit('Provide generated owner, customer and cashier passwords through stdin')
def login(username,password):
    return api('/api/auth/login','POST',{'username':username,'password':password})['accessToken']
owner_token=login('portal.owner',passwords[0])
customer_token=login('portal.customer',passwords[1])
cashier_token=login('portal.cashier',passwords[2])
del passwords
token=cashier_token
assert set(api('/api/auth/me')['roles'])=={'CASHIER'}
api('/api/v1/billing/invoices',status=403)
api('/api/v1/vehicles',status=403)
token=owner_token
me=api('/api/auth/me')
assert me['roles']==['OWNER'] or set(me['roles'])=={'OWNER'}
assert {'payment:create','billing:issue','service:update','ledger:read'}.issubset(me['permissions'])
customer=find('/api/v1/customers','mobile','0770000421')
vehicle=find('/api/v1/vehicles','vehicleNumber','DMO-0421')
tech=find('/api/employees','employeeCode','IND-TECH')
service=find('/api/service-items','name','Engine oil service')
store=find('/api/inventory/stores','storeCode','MAIN')
oil=find('/api/inventory/items','itemCode','DEMO-OIL')
filt=find('/api/inventory/items','itemCode','DEMO-FILTER')
assert money(oil['currentQuantity'])==20 and money(filt['currentQuantity'])==10
date=(datetime.now(ZoneInfo('Asia/Colombo')).date()+timedelta(days=1)).isoformat()
token=customer_token
assert set(api('/api/auth/me')['roles'])=={'CUSTOMER'}
own=rows(api('/api/customer/vehicles'))
assert len(own)==1 and own[0]['id']==vehicle['id']
api('/api/v1/billing/invoices',status=403)
api('/api/service-jobs',status=403)
appt=api('/api/customer/appointments','POST',{'vehicleId':vehicle['id'],'requestedDate':date,'serviceDescription':'Synthetic oil and filter service'},status=201)
aid=appt['appointmentId']
assert appt['status']=='PENDING'
token=owner_token
assert api(f'/api/v1/appointments/{aid}/approve','PATCH',{'confirmedDate':date,'appointmentTime':'10:00','staffNotes':'Independent smoke'})['status']=='APPROVED'
job=api('/api/service-jobs','POST',{'appointmentId':aid,'assignedEmployeeId':tech['id'],'complaintDescription':'Synthetic oil service'})
jid=job['id']
assert job['appointmentId']==aid and job['status']=='PENDING'
api('/api/service-jobs','POST',{'appointmentId':aid},status=409)
api(f'/api/v1/appointments/{aid}/cancel','PATCH',{'reason':'Smoke must reject linked appointment'},status=409)
api(f'/api/service-jobs/{jid}/status?status=IN_PROGRESS','PATCH')
line=api('/api/service-job-items','POST',{'serviceJobId':jid,'serviceItemId':service['id'],'labourHours':2,'labourRate':1,'totalAmount':1})
assert money(line['totalAmount'])==3000
for item,qty,total,remaining in [(oil,4,6000,16),(filt,1,1250,9)]:
    part=api('/api/service-job-parts','POST',{'serviceJobId':jid,'partId':item['id'],'storeLocationId':store['id'],'quantity':qty,'unitPrice':1,'totalAmount':1})
    assert money(part['totalAmount'])==total
    assert money(api(f"/api/inventory/items/{item['id']}")['currentQuantity'])==remaining
    moves=rows(api(f"/api/inventory/stock-transactions/item/{item['id']}/store/{store['id']}"))
    matched=[x for x in moves if x.get('transactionType')=='STOCK_OUT' and x.get('referenceId')==part['id']]
    assert len(matched)==1 and matched[0]['performedBy']==me['accountId']
assert api(f'/api/service-jobs/{jid}/status?status=COMPLETED','PATCH')['status']=='COMPLETED'
assert api(f'/api/v1/appointments/{aid}')['status']=='DONE'
token=customer_token
assert any(x.get('id',x.get('appointmentId'))==aid and x['status']=='DONE' for x in rows(api('/api/customer/appointments')))
token=owner_token
history=api(f'/api/v1/history/job/{jid}')
assert money(history['totalCost'])==10250
assert api(f'/api/service-jobs/{jid}/status?status=COMPLETED','PATCH')['status']=='COMPLETED'
assert api(f'/api/v1/history/job/{jid}')['id']==history['id']
invoice=api('/api/v1/billing/invoices/drafts','POST',{'serviceJobId':jid})
iid=invoice['id']
assert money(invoice['totalAmount'])==10250
assert api(f'/api/v1/billing/invoices/{iid}/issue','POST')['status']=='ISSUED'
key=str(uuid.uuid4()); first={'amount':5000,'paymentMethod':'CASH'}
payment=api(f'/api/v1/billing/invoices/{iid}/payments','POST',first,key=key)
assert api(f'/api/v1/billing/invoices/{iid}/payments','POST',first,key=key)['id']==payment['id']
assert money(api(f'/api/v1/billing/invoices/{iid}/payments/summary')['outstandingBalance'])==5250
api(f'/api/service-jobs/{jid}/status?status=CLOSED','PATCH',status=409)
key2=str(uuid.uuid4()); second={'amount':5250,'paymentMethod':'CASH'}
final=api(f'/api/v1/billing/invoices/{iid}/payments','POST',second,key=key2)
assert api(f'/api/v1/billing/invoices/{iid}/payments','POST',second,key=key2)['id']==final['id']
assert api(f'/api/v1/billing/invoices/{iid}/payments/summary')['invoiceStatus']=='PAID'
assert api(f'/api/service-jobs/{jid}/status?status=CLOSED','PATCH')['status']=='CLOSED'
assert api(f'/api/v1/history/job/{jid}')['invoiceId']==iid
assert len([x for x in rows(api('/api/v1/billing/ledger')) if x['invoice_id']==iid])==2
for kind in ('dashboard','operational','stock','financial'): api('/api/v1/reports/'+kind+'?period=MONTHLY')
print(f'PASS: owner/customer/cashier signed-JWT core workflow; appointment={aid}, job={jid}, invoice={iid}; LKR 10,250 settled; 2 receipts; history linked')

assert any(j['id']==aid for j in rows(api('/api/v1/appointments')))
assert any(t['id']==tech['id'] and 'paymentRate' not in t for t in rows(api('/api/service-jobs/technicians')))
def get(path): return api('/api/'+path)
root='/api/v1/billing/invoices'
def draft(q=1):
 return {'requestId':str(uuid.uuid4()),'invoiceType':'VAT','customerId':customer['id'],'vehicleId':vehicle['id'],'storeId':store['id'],'items':[{'itemType':'PART','referenceId':oil['id'],'quantity':q,'discount':100,'unitPrice':1500}], 'issue':False}
def stock():return get('inventory/items/'+str(oil['id']))['currentQuantity']
old=stock()
data=draft()
r=api(root+'/direct','POST',data)
assert stock()==old and r['totalAmount']==1652,r
i=r['id']
data['items'][0]['quantity']=2
r=api(root+'/direct/'+str(i),'PUT',data)
assert r['totalAmount']==3422,r
r=api(root+'/'+str(i)+'/issue','POST')
assert stock()==old-2 and r['status']=='ISSUED'
api(root+'/'+str(i)+'/issue','POST',status=409)
assert stock()==old-2
api(root+'/direct','POST',dict(draft(999),issue=True),status=409)
assert stock()==old-2
api(root+'/'+str(i)+'/payments','POST',dict(amount=3422,paymentMethod='CASH'),key=str(uuid.uuid4()))
assert api(root+'/'+str(i))['status']=='PAID'
token=customer_token
api(root+'/direct','POST',draft(),status=403)
assert len(rows(get('customer/bookings'))) == 1
assert len(rows(get('customer/service-history'))) == 1
print('PASS direct invoice, VAT, discount, single stock debit, rollback, payment and customer permissions')
token=owner_token
def stock():return get('inventory/items/'+str(oil['id']))['currentQuantity']
old=stock()
grn='/api/inventory/grns'
item={'stockItemId':oil['id'],'receivedQuantity':4,'unitCost':1000,'allocations':[{'storeLocationId':store['id'],'allocatedQuantity':4}],'packSize':4,'packCount':1,'packCost':4000}
body={'supplierId':1,'invoiceNumber':'TEST-'+str(uuid.uuid4()),'purchaseDate':datetime.now(ZoneInfo('Asia/Colombo')).date().isoformat(),'items':[item]}
res=api(grn,'POST',body,status=(200,201)); assert res['items'][0]['packCount']==1 and res['status']=='DRAFT'
path=grn+'/'+str(res['id'])
assert stock()==old
body['invoiceNumber']+='A'
assert api(path,'PUT',body)['invoiceNumber']==body['invoiceNumber']
api(path+'/confirm','POST')
assert stock()==old+4
api(path+'/confirm','POST',status=409)
api(path+'/reverse','POST',{'reason':'Synthetic reversal'})
assert stock()==old
print('PASS draft, edit, packs, confirm, duplicate guard, reversal')
