"use client";

import {useRef,useState} from "react";
import {useRouter} from "next/navigation";
import {change,label,money} from "../lib/api";

export type Row=Record<string,string|number|boolean|null>;
export function Table({rows,actions}:{rows:Row[];actions?:(row:Row)=>React.ReactNode}){
  if(!rows.length)return <p className="empty">No records yet.</p>;
  const fields=Object.keys(rows[0]).filter(key=>!["id","supplier_id","description"].includes(key));
  return <div className="table-scroll"><table><thead><tr>{fields.map(key=><th key={key}>{label(key.replace("_minor",""))}</th>)}{actions&&<th>Actions</th>}</tr></thead>
    <tbody>{rows.map((row,i)=><tr key={String(row.id||row.booking_id||i)}>{fields.map(key=><td key={key}>{typeof row[key]==="number"&&key.endsWith("_minor")?money(Number(row[key])):typeof row[key]==="boolean"?(row[key]?"Yes":"No"):String(row[key]??"—")}</td>)}{actions&&<td>{actions(row)}</td>}</tr>)}</tbody></table></div>;
}
export function StaffActions({section,rows,products=[],suppliers=[],requests=[]}:{section:string;rows:Row[];products?:Row[];suppliers?:Row[];requests?:Row[]}){
  const router=useRouter(),[error,setError]=useState(""),[notice,setNotice]=useState(""),[busy,setBusy]=useState(false),[editing,setEditing]=useState<Row>();
  const refundKeys=useRef(new Map<string,string>());
  async function submit(path:string,body:unknown,method="POST",refundOperation?:string){
    setBusy(true);setError("");setNotice("");
    let key=refundOperation?refundKeys.current.get(refundOperation):undefined;
    if(refundOperation&&!key){key=crypto.randomUUID();refundKeys.current.set(refundOperation,key);}
    try{
      const result=await change<{status?:string}|undefined>(path,body,method,key);
      if(refundOperation)refundKeys.current.delete(refundOperation);
      setNotice(result?.status==="PENDING"?"Refund submitted for verification.":result?.status==="FAILED"?"The gateway rejected the refund.":"Saved.");
      setEditing(undefined);router.refresh();
    }
    catch(e){setError(e instanceof Error?e.message:"Could not save the record.");}
    finally{setBusy(false);}
  }
  return <div className="staff-content">{error&&<p role="alert" className="error">{error}</p>}{notice&&<p role="status">{notice}</p>}
    {section==="refunds"&&<><h2>Cancellation requests</h2><Table rows={requests} actions={row=>row.status==="REQUESTED"&&<button className="button small" disabled={busy} onClick={()=>void submit("/admin/bookings/"+row.booking_id+"/cancel",{})}>Approve cancellation</button>}/><h2>Refundable payments</h2></>}
    <Table rows={rows} actions={["quotes","enquiries","refunds","products","suppliers","destinations","pricing","pickups"].includes(section)?row=>{
      if(section==="quotes"&&row.status==="REQUESTED")return <form className="fields" onSubmit={event=>{
        event.preventDefault();const d=new FormData(event.currentTarget,event.nativeEvent instanceof SubmitEvent?event.nativeEvent.submitter:undefined);
        void submit("/admin/quotes/"+row.id+"/offer",{supplierReference:d.get("supplierReference"),approved:d.get("action")==="offer"});
      }}><input aria-label="Supplier reference" name="supplierReference" placeholder="Supplier reference" maxLength={120} required/><button className="button small" name="action" value="offer" disabled={busy}>Issue offer</button><button className="button outline small" name="action" value="reject" disabled={busy}>Reject</button></form>;
      if(section==="enquiries")return <div className="fields">
        {row.account_linked&&["NEW","OFFERED"].includes(String(row.status))&&<button className="button small" onClick={()=>setEditing(row)}>{row.status==="OFFERED"?"Revise offer":"Create offer"}</button>}
        {row.status==="NEW"&&<button className="button outline small" disabled={busy} onClick={()=>void submit("/admin/enquiries/"+row.id+"/resolve",{})}>Resolve</button>}
      </div>;
      if(section==="refunds"&&Number(row.refundable_minor)>0&&["demo","razorpay"].includes(String(row.provider)))return <form className="fields" onSubmit={event=>{
        event.preventDefault();const d=new FormData(event.currentTarget), amountMinor=Number(d.get("amount"));
        void submit("/admin/refunds",{paymentId:row.id,amountMinor},"POST",row.provider==="razorpay"?`${row.id}:${amountMinor}`:undefined);
      }}>
        <input aria-label="Refund in paise" name="amount" type="number" min={1} max={Number(row.refundable_minor)} defaultValue={Number(row.refundable_minor)} required/><button className="button small" disabled={busy}>{row.provider==="demo"?"Demo refund":"Request Razorpay refund"}</button></form>;
      if(["products","suppliers","destinations","pricing","pickups"].includes(section))return <button className="button outline small" onClick={()=>setEditing(row)}>Edit</button>;
    }:undefined}/>
    {section==="suppliers"&&<form key={String(editing?.id||"new")} className="panel fields staff-form" onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/suppliers"+(editing?"/"+editing.id:""),{name:d.get("name"),currency:d.get("currency"),contact:d.get("contact"),active:d.get("active")==="on"},editing?"PUT":"POST");
    }}><h2>{editing?"Edit supplier":"Add supplier"}</h2><label>Supplier name<input name="name" defaultValue={String(editing?.name||"")} required maxLength={140}/></label>
      <label>Currency<input name="currency" defaultValue={String(editing?.currency||"THB")} pattern="[A-Z]{3}" required/></label><label>Contact<input name="contact" defaultValue={String(editing?.contact||"")} maxLength={300}/></label>
      <label className="check"><input type="checkbox" name="active" defaultChecked={editing?.active!==false}/>Active</label><button className="button" disabled={busy}>Save supplier</button>{editing&&<button type="button" className="button outline" onClick={()=>setEditing(undefined)}>Cancel edit</button>}</form>}
    {section==="products"&&<form key={String(editing?.id||"new")} className="panel fields staff-form" onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/products"+(editing?"/"+editing.id:""),{slug:d.get("slug"),title:d.get("title"),description:d.get("description"),city:d.get("city"),type:d.get("type"),
        nights:Number(d.get("nights")),baseMinor:Number(d.get("price")),depositPercent:Number(d.get("deposit")),mode:d.get("mode"),published:d.get("published")==="on",supplierId:d.get("supplier")||null},editing?"PUT":"POST");
    }}><h2>{editing?"Edit product":"Add product"}</h2><div className="two-fields"><label>Title<input name="title" defaultValue={String(editing?.title||"")} required maxLength={170}/></label><label>Slug<input name="slug" defaultValue={String(editing?.slug||"")} pattern="[a-z0-9]+(-[a-z0-9]+)*" required/></label></div>
      <label>Description<textarea name="description" defaultValue={String(editing?.description||"")} required maxLength={1500}/></label>
      <div className="two-fields"><label>City<select name="city" defaultValue={String(editing?.city||"bangkok")}>{["bangkok","pattaya","phuket","krabi","chiang-mai"].map(city=><option key={city}>{city}</option>)}</select></label>
      <label>Type<select name="type" defaultValue={String(editing?.type||"PACKAGE")}>{["PACKAGE","HOTEL","ACTIVITY","TRANSFER"].map(t=><option key={t}>{t}</option>)}</select></label></div>
      <div className="two-fields"><label>Nights<input name="nights" type="number" min={0} max={30} defaultValue={Number(editing?.nights??3)} required/></label><label>Base price (paise)<input name="price" type="number" min={1} defaultValue={Number(editing?.base_minor??100000)} required/></label></div>
      <div className="two-fields"><label>Deposit percentage<input name="deposit" type="number" min={1} max={100} defaultValue={Number(editing?.deposit_percent??30)} required/></label><label>Mode<select name="mode" defaultValue={String(editing?.mode||"REQUEST")}><option>REQUEST</option><option>INSTANT</option></select></label></div>
      <label>Supplier<select name="supplier" defaultValue={String(editing?.supplier_id||"")}><option value="">Select supplier</option>{suppliers.map(s=><option key={String(s.id)} value={String(s.id)}>{s.name}</option>)}</select></label>
      <label className="check"><input name="published" type="checkbox" defaultChecked={Boolean(editing?.published)}/>Published</label>
      <button className="button" disabled={busy}>Save product</button>{editing&&<button type="button" className="button outline" onClick={()=>setEditing(undefined)}>Cancel edit</button>}</form>}
    {section==="inventory"&&<form className="panel fields staff-form" onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/inventory",{productId:d.get("product"),date:d.get("date"),capacity:Number(d.get("capacity"))},"PUT");
    }}><h2>Set dated capacity</h2><label>Product ID<input name="product" required list="instant-products"/></label>
      <datalist id="instant-products">{products.filter(p=>p.mode==="INSTANT").map(p=><option key={String(p.id)} value={String(p.id)}>{p.title}</option>)}</datalist>
      <label>Service date<input type="date" name="date" required/></label><label>Capacity<input name="capacity" type="number" min={0} max={10000} required/></label><button className="button" disabled={busy}>Save capacity</button></form>}
    {section==="destinations"&&<form className="panel fields staff-form" key={String(editing?.id||notice)} onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/destinations",{slug:d.get("slug"),name:d.get("name"),description:d.get("description"),image:d.get("image"),published:d.get("published")==="on"},"PUT");
    }}><h2>{editing?"Edit destination":"Add destination"}</h2>
      <label>Name<input name="name" required maxLength={100} defaultValue={String(editing?.name||"")}/></label>
      <label>Slug<input name="slug" required readOnly={!!editing} pattern="[a-z0-9]+(-[a-z0-9]+)*" defaultValue={String(editing?.slug||"")}/></label>
      <label>Description<textarea name="description" required maxLength={1500} defaultValue={String(editing?.description||"")}/></label>
      <label>Image<select name="image" defaultValue={String(editing?.image||"thailand")}>{["thailand","bangkok","islands","krabi","mountains"].map(image=><option key={image}>{image}</option>)}</select></label>
      <label className="check"><input name="published" type="checkbox" defaultChecked={editing?.published!==false}/>Published</label>
      <button className="button" disabled={busy}>Save destination</button>{editing&&<button className="button outline" type="button" onClick={()=>setEditing(undefined)}>Cancel edit</button>}</form>}
    {section==="pricing"&&<form className="panel fields staff-form" key={String(editing?.product_id||"")+String(editing?.start_date||"")+notice} onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/pricing",{productId:d.get("product"),start:d.get("start"),end:d.get("end"),multiplier:Number(d.get("multiplier")),priority:Number(d.get("priority"))},"PUT");
    }}><h2>Seasonal price multiplier</h2>
      <label>Product ID<input name="product" list="priced-products" required defaultValue={String(editing?.product_id||"")}/></label>
      <datalist id="priced-products">{products.map(p=><option key={String(p.id)} value={String(p.id)}>{p.title}</option>)}</datalist>
      <div className="two-fields"><label>Start<input name="start" type="date" required defaultValue={String(editing?.start_date||"")}/></label><label>End<input name="end" type="date" required defaultValue={String(editing?.end_date||"")}/></label></div>
      <div className="two-fields"><label>Multiplier<input name="multiplier" type="number" step="0.0001" min="0.01" max="20" required defaultValue={Number(editing?.multiplier||1.2)}/></label><label>Priority<input name="priority" type="number" min="1" max="1000" required defaultValue={Number(editing?.priority||10)}/></label></div>
      <button className="button" disabled={busy}>Save price rule</button></form>}
    {section==="pickups"&&editing&&<form className="panel fields staff-form" key={String(editing.id)} onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/pickups",{bookingId:editing.id,localTime:d.get("time"),location:d.get("location"),notes:d.get("notes")},"PUT");
    }}><h2>Pickup for {editing.reference}</h2>
      <label>Local time (Asia/Bangkok)<input name="time" type="datetime-local" required defaultValue={String(editing.local_time||"")}/></label>
      <label>Meeting point<input name="location" required maxLength={300} defaultValue={String(editing.location||"")}/></label>
      <label>Notes<textarea name="notes" maxLength={600} defaultValue={String(editing.notes||"")}/></label>
      <button className="button" disabled={busy}>Save pickup</button></form>}
    {section==="supplier-rates"&&<form className="panel fields staff-form" onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/supplier-rates",{productId:d.get("product"),start:d.get("start"),end:d.get("end"),currency:d.get("currency"),
        amount:Number(d.get("amount")),markup:Number(d.get("markup")),priority:Number(d.get("priority"))},"PUT");
    }}><h2>Set a dated supplier rate</h2>
      <label>Product ID<input name="product" list="supplier-pricing-products" required/></label>
      <datalist id="supplier-pricing-products">{products.filter(p=>p.supplier_id).map(p=><option key={String(p.id)} value={String(p.id)}>{p.title}</option>)}</datalist>
      <div className="two-fields"><label>Start<input name="start" type="date" required/></label><label>End<input name="end" type="date" required/></label></div>
      <div className="two-fields"><label>Currency<select name="currency"><option>THB</option><option>INR</option></select></label><label>Amount in major units<input name="amount" type="number" min=".01" step=".01" required/></label></div>
      <div className="two-fields"><label>Markup percent<input name="markup" type="number" min="0" max="300" step=".0001" defaultValue={0} required/></label>
      <label>Priority<input name="priority" type="number" min="1" max="1000" defaultValue={10} required/></label></div>
      <button className="button" disabled={busy}>Save supplier rate</button></form>}
    {section==="exchange-rates"&&<form className="panel fields staff-form" onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/exchange-rates",{observedOn:d.get("date"),thbToInr:Number(d.get("rate"))},"PUT");
    }}><h2>Enter an exchange rate</h2><label>Observation date<input name="date" type="date" required/></label>
      <label>INR per 1 THB<input name="rate" type="number" min=".000001" max="999" step=".000001" required/></label><button className="button" disabled={busy}>Save exchange rate</button></form>}
    {section==="enquiries"&&editing&&<form className="panel fields staff-form" key={String(editing.id)} onSubmit={event=>{
      event.preventDefault();const d=new FormData(event.currentTarget);
      void submit("/admin/enquiries/"+editing.id+"/offer",{productId:d.get("product"),travelStart:d.get("date"),travellers:Number(d.get("travellers")),
        totalMinor:Number(d.get("total")),supplierReference:d.get("reference")});
    }}><h2>Offer for {editing.name}</h2>
      <label>On-request package<select name="product" required><option value="">Choose package</option>
        {products.filter(p=>p.type==="PACKAGE"&&p.mode==="REQUEST"&&p.published).map(p=><option key={String(p.id)} value={String(p.id)}>{p.title}</option>)}</select></label>
      <div className="two-fields"><label>Travel start<input type="date" name="date" required/></label><label>Travellers<input name="travellers" type="number" min={1} max={20} defaultValue={2} required/></label></div>
      <label>Offer total (paise)<input name="total" type="number" min={1} max={200000000} required/></label>
      <label>Verified supplier reference<input name="reference" maxLength={120} required/></label>
      <button className="button" disabled={busy}>Issue account offer</button><button className="button outline" type="button" onClick={()=>setEditing(undefined)}>Cancel edit</button></form>}
  </div>;
}
