export class BodyTooLarge extends Error {}

export async function readBoundedBody(request: Request, limit: number): Promise<Uint8Array<ArrayBuffer>> {
  const contentLength=request.headers.get("content-length");
  if (contentLength!==null && Number(contentLength)>limit) throw new BodyTooLarge();
  const reader=request.body?.getReader();
  if(!reader)return new Uint8Array();
  const chunks:Uint8Array[]=[];
  let length=0;
  try {
    for (;;) {
      const {value,done}=await reader.read();
      if(done)break;
      length+=value.byteLength;
      if (length>limit) {
        void reader.cancel().catch(()=>undefined);
        throw new BodyTooLarge();
      }
      chunks.push(value);
    }
  } finally {
    reader.releaseLock();
  }
  const body=new Uint8Array(length);
  let offset=0;
  for(const chunk of chunks){body.set(chunk,offset);offset+=chunk.length;}
  return body;
}
