import re,sqlite3
src=open('../app/src/main/java/com/vyapaarvoice/app/Db.java').read()
# extract CREATE statements
body=src[src.index('public void onCreate'):src.index('public void onUpgrade')]
parts=re.findall(r'db\.execSQL\((.*?)\);',body,re.S)
stmts=[''.join(re.findall(r'"((?:[^"\\]|\\.)*)"',p)) for p in parts]
cx=sqlite3.connect(':memory:'); cx.execute('PRAGMA foreign_keys=ON')
for s in stmts: cx.execute(s)
print('tables created from Db.java:',len(stmts))
CB="CASE t.type WHEN 'CREDIT_SALE' THEN t.amount WHEN 'CUSTOMER_PAYMENT' THEN -t.amount ELSE 0 END"
SB="CASE t.type WHEN 'SUPPLIER_PURCHASE' THEN t.amount WHEN 'SUPPLIER_PAYMENT' THEN -t.amount ELSE 0 END"
def party_sql(sup,where=''):
    e=SB if sup else CB; tb='suppliers' if sup else 'customers'; col='supplier_id' if sup else 'customer_id'
    return f"SELECT p._id,p.name,p.phone,COALESCE(SUM({e}),0) FROM {tb} p LEFT JOIN transactions t ON t.{col}=p._id {where} GROUP BY p._id ORDER BY p.name COLLATE NOCASE"
def total(sup):
    e=SB if sup else CB; col='supplier_id' if sup else 'customer_id'
    return cx.execute(f"SELECT COALESCE(SUM(b),0) FROM (SELECT SUM({e}) AS b FROM transactions t WHERE t.{col} IS NOT NULL GROUP BY t.{col} HAVING b>0)").fetchone()[0]
cx.execute("insert into customers(name,created_at) values('Rahul',1)")
cx.execute("insert into customers(name,created_at) values('Sita',1)")
cx.execute("insert into suppliers(name,created_at) values('Mehta',1)")
def add(ref,typ,cid,sid,amt):
    cx.execute("insert into transactions(ref,type,customer_id,supplier_id,party_name,amount,created_at) values(?,?,?,?,?,?,?)",(ref,typ,cid,sid,'x',amt,1000))
add('a','CREDIT_SALE',1,None,35000); add('b','CUSTOMER_PAYMENT',1,None,10000)
add('c','CREDIT_SALE',2,None,5000); add('d','CUSTOMER_PAYMENT',2,None,9000)   # Sita overpaid -> advance
add('e','SUPPLIER_PURCHASE',None,1,80000); add('f','SUPPLIER_PAYMENT',None,1,30000)
add('g','CASH_SALE',None,None,100000); add('h','EXPENSE',None,None,20000)
bal={r[1]:r[3] for r in cx.execute(party_sql(False))}
assert bal=={'Rahul':25000,'Sita':-4000},bal
assert {r[1]:r[3] for r in cx.execute(party_sql(True))}=={'Mehta':50000}
assert total(False)==25000, total(False)   # advance not netted against other customers
assert total(True)==50000
# supplier txns never affect customer balance and vice versa
# duplicate ref rejected
try: add('a','CASH_SALE',None,None,1); raise SystemExit('dup allowed!')
except sqlite3.IntegrityError: pass
# zero amount rejected
try: add('z','CASH_SALE',None,None,0); raise SystemExit('zero allowed!')
except sqlite3.IntegrityError: pass
# duplicate customer name (case-insensitive) rejected
try: cx.execute("insert into customers(name,created_at) values('rahul',1)"); raise SystemExit('dup name allowed!')
except sqlite3.IntegrityError: pass
# deleting customer keeps transactions, unlinks them
cx.execute("delete from customers where _id=1")
assert cx.execute("select count(*) from transactions where ref in ('a','b')").fetchone()[0]==2
assert cx.execute("select customer_id from transactions where ref='a'").fetchone()[0] is None
assert total(False)==0
# today's sales sum
assert cx.execute("select sum(amount) from transactions where type in ('CASH_SALE','CREDIT_SALE')").fetchone()[0]==140000
print('SQL logic checks passed')
