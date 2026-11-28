"use client";

import Link from "next/link";
import {useRouter} from "next/navigation";
import {useRef,useState} from "react";
import {z} from "zod";
import {Booking,change,label,money,Product,Quote} from "../lib/api";

const quoteInput=z.object({productId:z.uuid(),travelStart:z.iso.date(),travelEnd:z.iso.date().optional(),adults:z.number().int().min(1).max(20),childrenAges:z.array(z.number().int().min(0).max(17)).max(12),rooms:z.number().int().min(1).max(10),currency:z.literal("INR")});
type Price={available:boolean;bookingMode:string;totalMinor:number;depositMinor:number;balanceMinor:number};
export function Builder({p,signedIn,email,returnTo}:{p:Product;signedIn:boolean;email:string;returnTo:string}){
  const [price,setPrice]=useState<Price>(),[quote,setQuote]=useState<Quote>(),[payload,setPayload]=useState<z.infer<typeof quoteInput>>();
  const [error,setError]=useState(""),[busy,setBusy]=useState(false),[accepted,setAccepted]=useState(false);
  const router=useRouter(),key=useRef("");
  async function run(action:()=>Promise<void>){
    setBusy(true);setError("");
    try{await action();}catch(e){setError(e instanceof Error?e.message:"Please try again.");}finally{setBusy(false);}
  }
  return <aside className="panel booking-panel">
    <span className="eyebrow">PLAN THIS TRIP</span>
    <h2>{p.mode==="REQUEST"?"Request a dated offer":"Check dates and price"}</h2>
    <p className="quiet">From <strong>{money(p.base_minor)}</strong> per {p.basis==="ROOM_NIGHT"?"room / night":p.basis==="VEHICLE"?"vehicle":"person"} · Demo</p>
    {!quote&&<form className="fields" onSubmit={event=>{
      event.preventDefault();setPrice(undefined);setPayload(undefined);const data=new FormData(event.currentTarget);
      void run(async()=>{
        const ages=String(data.get("ages")||"").split(",").map(s=>s.trim()).filter(Boolean).map(Number);
        const validated=quoteInput.safeParse({productId:p.id,travelStart:data.get("start"),travelEnd:data.get("end")||undefined,adults:Number(data.get("adults")),childrenAges:ages,rooms:Number(data.get("rooms")||1),currency:"INR"});
        if(!validated.success)throw Error("Enter valid travel dates, group size and child ages.");
        setPrice(await change<Price>("/availability/check",validated.data));setPayload(validated.data);
      });
    }}>
      <label>{p.type==="HOTEL"?"Check-in":"Travel start"}<input type="date" name="start" required/></label>
      {p.type==="HOTEL"&&<label>Check-out<input type="date" name="end" required/></label>}
      <div className="two-fields"><label>Adults<input name="adults" type="number" defaultValue={2} min={1} max={20} required/></label>
      {p.type==="HOTEL"&&<label>Rooms<input name="rooms" type="number" defaultValue={1} min={1} max={10} required/></label>}</div>
      <label>Child ages, if travelling<input name="ages" placeholder="Example: 6, 10"/></label>
      <button className="button" disabled={busy}>Check price</button>
    </form>}
    {price&&!quote&&<div className="price-breakdown"><dl><dt>Demo trip total</dt><dd>{money(price.totalMinor)}</dd><dt>Due at booking</dt><dd>{money(price.depositMinor)}</dd><dt>Remaining balance</dt><dd>{money(price.balanceMinor)}</dd></dl>
      {!price.available&&price.bookingMode==="INSTANT"?<p role="status">No availability for these dates or group size.</p>:signedIn?
      <button className="button" disabled={busy} onClick={()=>void run(async()=>{setQuote(await change<Quote>("/quotes",payload));})}>{p.mode==="REQUEST"?"Request supplier confirmation":"Create quote"}</button>
      :<Link className="button" href={"/auth/login?next="+encodeURIComponent(returnTo)}>Sign in to continue</Link>}
    </div>}
    {quote?.status==="REQUESTED"&&<div className="price-breakdown" role="status"><p>Your request is with the trip team.</p><Link href="/account/bookings">View my quote requests</Link></div>}
    {quote&&payload&&quote.status!=="REQUESTED"&&<form className="fields price-breakdown" onSubmit={event=>{
      event.preventDefault();const data=new FormData(event.currentTarget);
      void run(async()=>{
        if(!accepted){await change("/quotes/"+quote.id+"/accept",{});setAccepted(true);}
        key.current ||= crypto.randomUUID();
        const b=await change<Booking>("/bookings",{quoteId:quote.id,quoteVersion:quote.version,acceptedPolicyVersion:quote.policy_version,
          travellers:data.getAll("traveller").map(name=>({name})),contact:{email:data.get("email"),phone:data.get("phone")}},"POST",key.current);
        router.push("/checkout/"+b.id);
      });
    }}>
      <p><strong>{money(quote.total_minor)}</strong> total · {money(quote.deposit_minor)} due now</p>
      <p className="quiet">Quote expires {new Date(quote.expires_at).toLocaleString("en-IN")}.</p>
      {Array.from({length:payload.adults+payload.childrenAges.length},(_,i)=><label key={i}>Traveller {i+1}<input name="traveller" required maxLength={100}/></label>)}
      <label>Contact email<input name="email" type="email" required defaultValue={email}/></label><label>Phone (optional)<input name="phone" type="tel" maxLength={30}/></label>
      <label className="check"><input type="checkbox" required/>I accept the <Link href="/cancellation">demo cancellation terms</Link>.</label>
      <button className="button" disabled={busy}>Reserve and continue</button>
    </form>}
    {error&&<p className="error" role="alert">{error}</p>}
  </aside>;
}
export function AcceptOffer({quote,email,people}:{quote:Quote;email:string;people:number}){
  const [status,setStatus]=useState(quote.status),[error,setError]=useState(""),[busy,setBusy]=useState(false);
  const key=useRef("");const router=useRouter();
  if(!["OFFERED","ACCEPTED"].includes(status))return null;
  return <form className="fields price-breakdown" onSubmit={event=>{
    event.preventDefault();const data=new FormData(event.currentTarget);
    setBusy(true);setError("");
    void (async()=>{
      if(status==="OFFERED"){await change("/quotes/"+quote.id+"/accept",{});setStatus("ACCEPTED");}
      key.current ||= crypto.randomUUID();
      const booking=await change<Booking>("/bookings",{quoteId:quote.id,quoteVersion:quote.version,acceptedPolicyVersion:quote.policy_version,
        travellers:data.getAll("traveller").map(name=>({name})),contact:{email:data.get("email")}},"POST",key.current);
      router.push("/checkout/"+booking.id);
    })().catch(e=>setError(e.message)).finally(()=>setBusy(false));
  }}>
    {Array.from({length:people},(_,i)=><label key={i}>Traveller {i+1}<input name="traveller" required maxLength={100}/></label>)}
    <label>Email<input name="email" required type="email" defaultValue={email}/></label>
    <label className="check"><input type="checkbox" required/>I accept the <Link href="/cancellation">demo cancellation terms</Link>.</label>
    <button className="button" disabled={busy}>Accept offer and reserve</button>{error&&<p role="alert" className="error">{error}</p>}
  </form>;
}
export type Milestone={id:string;milestone:string;amount_minor:number;due_at:string;status:string};
type PaymentAttempt={id:string;provider:string;provider_order_id:string;amount_minor:number;currency:string;checkout_key?:string};
type RazorpayWindow=Window & {Razorpay?:new(options:{key:string;order_id:string;amount:number;currency:string;name:string;
  handler:()=>void;modal:{ondismiss:()=>void}})=>{open:()=>void}};
async function openSandbox(payment:PaymentAttempt,onReturn:()=>void,onDismiss:()=>void){
  const checkout=window as RazorpayWindow;
  if(!checkout.Razorpay){
    await new Promise<void>((resolve,reject)=>{
      const script=document.createElement("script");
      script.src="https://checkout.razorpay.com/v1/checkout.js";
      script.onload=()=>resolve();
      script.onerror=()=>{script.remove();reject(Error("Sandbox checkout could not be loaded."));};
      document.head.append(script);
    });
  }
  if(!checkout.Razorpay || !payment.checkout_key)throw Error("Sandbox checkout is unavailable.");
  new checkout.Razorpay({key:payment.checkout_key,order_id:payment.provider_order_id,amount:payment.amount_minor,
    currency:payment.currency,name:"ThaiJourney sandbox",handler:onReturn,modal:{ondismiss:onDismiss}}).open();
}
export function Payments({booking,schedule}:{booking:Booking;schedule:Milestone[]}){
  const router=useRouter(),[attempt,setAttempt]=useState<string>(),[error,setError]=useState(""),[busy,setBusy]=useState(false);
  async function run(action:()=>Promise<void>){
    setBusy(true);setError("");
    try{await action();}catch(e){setError(e instanceof Error?e.message:"Payment could not be completed.");}finally{setBusy(false);}
  }
  return <div className="panel fields">
    <h2>Payment schedule</h2><p>Test payments only. No money is charged.</p>
    {schedule.map(m=><div className="schedule" key={m.id}><div><strong>{label(m.milestone)}</strong><small>{label(m.status)} · Due {new Date(m.due_at).toLocaleDateString("en-IN")}</small></div><strong>{money(m.amount_minor)}</strong>
      {m.status==="DUE"&&((booking.status==="CONFIRMED"&&m.milestone==="BALANCE")||(booking.status==="PENDING_PAYMENT"&&m.milestone!=="BALANCE"))&&
        <button disabled={busy||!!attempt} className="button small" onClick={()=>void run(async()=>{
          const payment=await change<PaymentAttempt>("/bookings/"+booking.id+"/payments",{milestoneId:m.id});
          if(payment.provider==="razorpay")await openSandbox(payment,()=>router.push("/payment/result?booking="+booking.id),()=>router.refresh());
          else setAttempt(payment.id);
        })}>Start demo payment</button>}</div>)}
    {attempt&&<div className="alert"><p>Simulated checkout</p>{[true,false].map(success=><button key={String(success)} className={success?"button small":"button outline small"} disabled={busy} onClick={()=>void run(async()=>{
      const result=await change<{status:string}>("/bookings/"+booking.id+"/payments/simulate",{paymentId:attempt,success});
      setAttempt(undefined);
      if(result.status==="SUCCESS")router.push("/booking-confirmation/"+booking.id);
      else{setError(result.status==="FAILED"?"The simulated payment failed. You can retry.":"The payment requires staff review.");router.refresh();}
    })}>{success?"Simulate success":"Simulate failure"}</button>)}</div>}
    {error&&<p className="error" role="alert">{error}</p>}
  </div>;
}
export function EnquiryForm({email=""}:{email?:string}){
  const [status,setStatus]=useState(""),[error,setError]=useState(""),[busy,setBusy]=useState(false);
  return <form className="panel fields" onSubmit={event=>{
    event.preventDefault();const form=event.currentTarget,d=new FormData(form);
    setBusy(true);setError("");setStatus("");
    const message=[d.get("message"),d.get("date")&&`Travel date: ${d.get("date")}`,d.get("budget")&&`Budget: INR ${d.get("budget")}`].filter(Boolean).join("\n");
    void change<{id:string}>("/enquiries",{name:d.get("name"),email:d.get("email"),message}).then(r=>{setStatus("Enquiry saved. Reference "+r.id);form.reset();})
      .catch(e=>setError(e.message)).finally(()=>setBusy(false));
  }}>
    <div className="two-fields"><label>Your name<input name="name" required maxLength={100}/></label><label>Email<input name="email" type="email" required defaultValue={email}/></label></div>
    <div className="two-fields"><label>Preferred date<input type="date" name="date"/></label><label>Approximate budget (₹)<input name="budget" type="number" min="0"/></label></div>
    <label>Tell us about your trip<textarea name="message" rows={5} maxLength={2850} required placeholder="Destinations, group size and what you’d like to do"/></label>
    <button className="button" disabled={busy}>Send enquiry</button>
    {status&&<p role="status">{status}</p>}{error&&<p className="error" role="alert">{error}</p>}
  </form>;
}
export function Cancellation({id}:{id:string}){
  const [status,setStatus]=useState(""),[error,setError]=useState(""),[busy,setBusy]=useState(false);
  return <form className="panel fields" onSubmit={event=>{
    event.preventDefault();const d=new FormData(event.currentTarget);setBusy(true);setError("");
    void change("/bookings/"+id+"/cancellation-requests",{reason:d.get("reason")}).then(()=>setStatus("Cancellation requested. Staff will review it."))
      .catch(e=>setError(e.message)).finally(()=>setBusy(false));
  }}><h2>Request cancellation</h2><label>Reason<textarea name="reason" rows={2} required maxLength={1500}/></label><button className="button outline" disabled={busy||!!status}>Send request</button>{status&&<p role="status">{status}</p>}{error&&<p role="alert" className="error">{error}</p>}</form>;
}
