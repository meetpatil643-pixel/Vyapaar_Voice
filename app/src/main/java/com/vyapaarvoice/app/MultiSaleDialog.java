package com.vyapaarvoice.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.TextWatcher;
import android.text.Editable;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Editable product cart for one inventory-linked sale. */
public final class MultiSaleDialog {
    private MultiSaleDialog() {}
    private static class Row { Spinner product; EditText qty, price; View root; }

    public static void show(Activity a, Runnable onSaved) {
        show(a, onSaved, null);
    }

    public static void show(Activity a, Runnable onSaved, String voiceTranscript) {
        Db db = Db.get(a);
        List<Db.Product> products = db.listProducts("");
        if (products.isEmpty()) { Ui.toast(a, "Add inventory products first."); return; }
        ScrollView scroll = new ScrollView(a);
        LinearLayout content = new LinearLayout(a); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(24,16,24,16);
        scroll.addView(content);
        TextView intro = new TextView(a);

        if (voiceTranscript != null && !voiceTranscript.trim().isEmpty()) {
            intro.setText(
                    "Voice input:\n\"" + voiceTranscript + "\"\n\n" +
                            "Review and manually add each product, quantity and price below."
            );
        } else {
            intro.setText(
                    "Add products, quantities and unit prices. Stock will update after confirmation."
            );
        }

        content.addView(intro);
        AutoCompleteTextView customer = new AutoCompleteTextView(a); customer.setHint("Customer name (optional for fully paid sale)"); customer.setSingleLine(true);
        customer.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_dropdown_item_1line, db.partyNames(false))); content.addView(customer);
        LinearLayout rows = new LinearLayout(a); rows.setOrientation(LinearLayout.VERTICAL); content.addView(rows);
        List<Row> rowList = new ArrayList<>();
        TextView totalView = new TextView(a); totalView.setTextSize(18); content.addView(totalView);
        EditText paid = new EditText(a); paid.setSingleLine(true); paid.setInputType(8194); paid.setHint("Amount received (₹)"); content.addView(paid);
        TextView credit = new TextView(a); content.addView(credit);
        Button addRow = new Button(a); addRow.setText("+ Add another product"); content.addView(addRow);
        Runnable recalc = () -> { long total=0; for(Row r:rowList){ int pos=r.product.getSelectedItemPosition(); if(pos>=0){long price=Fmt.parsePriceOrZero(r.price.getText().toString()); double q=Fmt.parseQtyOrZero(r.qty.getText().toString()); if(price>=0 && q>0) total+=Math.round(q*price);} } totalView.setText("Total: "+Fmt.money(total)); long p=Fmt.parsePriceOrZero(paid.getText().toString()); credit.setText("Outstanding: "+Fmt.money(Math.max(0,total-(p<0?0:p)))); };
        Runnable add = () -> { Row r=new Row(); r.root=new LinearLayout(a); ((LinearLayout)r.root).setOrientation(LinearLayout.VERTICAL); r.root.setPadding(0,12,0,12);
            String[] names=new String[products.size()]; for(int i=0;i<products.size();i++) names[i]=products.get(i).name+" (stock "+Fmt.qty(products.get(i).quantity)+" "+products.get(i).unit+")";
            r.product=new Spinner(a); r.product.setAdapter(new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,names));
            LinearLayout fields=new LinearLayout(a); fields.setOrientation(LinearLayout.HORIZONTAL); r.qty=new EditText(a); r.qty.setHint("Qty"); r.qty.setSingleLine(true); r.qty.setInputType(8194); r.qty.setText("1"); r.price=new EditText(a); r.price.setHint("Price ₹"); r.price.setSingleLine(true); r.price.setInputType(8194); r.price.setText(Fmt.paiseToInput(products.get(0).sellPrice)); fields.addView(r.qty,new LinearLayout.LayoutParams(0,-2,1)); fields.addView(r.price,new LinearLayout.LayoutParams(0,-2,2));
            r.product.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){r.price.setText(Fmt.paiseToInput(products.get(pos).sellPrice));recalc.run();} public void onNothingSelected(android.widget.AdapterView<?> p){} });
            TextWatcher watcher=new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int af){} public void onTextChanged(CharSequence s,int st,int before,int count){recalc.run();} public void afterTextChanged(Editable e){}}; r.qty.addTextChangedListener(watcher); r.price.addTextChangedListener(watcher);
            Button remove=new Button(a); remove.setText("Remove item"); remove.setOnClickListener(v->{if(rowList.size()>1){rows.removeView(r.root);rowList.remove(r);recalc.run();}});
            ((LinearLayout)r.root).addView(r.product); ((LinearLayout)r.root).addView(fields); ((LinearLayout)r.root).addView(remove); rows.addView(r.root); rowList.add(r); recalc.run(); };
        addRow.setOnClickListener(v->add.run()); paid.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int af){} public void onTextChanged(CharSequence s,int st,int before,int count){recalc.run();} public void afterTextChanged(Editable e){}}); add.run();
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Multi-item sale").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Review",null).create();
        dialog.setOnShowListener(d->{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{List<Db.SaleItem> items=new ArrayList<>(); long total=0; for(Row r:rowList){int pos=r.product.getSelectedItemPosition(); if(pos<0)continue; Db.Product p=products.get(pos); double q=Fmt.parseQtyOrZero(r.qty.getText().toString()); long price=Fmt.parsePriceOrZero(r.price.getText().toString()); if(q<=0||price<0){Ui.toast(a,"Enter a valid quantity and price for every item.");return;} Db.SaleItem item=new Db.SaleItem(p.id,p.name,q,price); items.add(item);total+=item.lineTotalPaise; }
            if(items.isEmpty()){Ui.toast(a,"Add at least one item.");return;} long received=Fmt.parsePriceOrZero(paid.getText().toString()); if(received<0) received=0; final long paymentAmount=received; if(paymentAmount>total){Ui.toast(a,"Payment cannot exceed the sale total.");return;} String name=customer.getText().toString().trim(); if(name.isEmpty()&&received<total){Ui.toast(a,"A customer is required for credit.");return;} if(name.isEmpty()&&received!=total){Ui.toast(a,"Anonymous sales must be paid in full.");return;}
            new AlertDialog.Builder(a).setTitle("Confirm sale").setMessage("Items: "+items.size()+"\nTotal: "+Fmt.money(total)+"\nReceived: "+Fmt.money(paymentAmount)+"\nOutstanding: "+Fmt.money(total-paymentAmount)+"\nCustomer: "+(name.isEmpty()?"Walk-in":name)+"\n\nStock will be deducted after saving.").setPositiveButton("Save sale",(dd,ww)->{long id=db.addSaleWithItems(UUID.randomUUID().toString(),-1,name,items,paymentAmount,"Multi-item sale","manual"); if(id<0){Ui.toast(a,"Sale not saved. Check available stock and retry.");return;} dialog.dismiss();Ui.toast(a,"Sale saved and stock updated.");if(onSaved!=null)onSaved.run();}).setNegativeButton("Back",null).show(); });}); dialog.show();
    }
}
