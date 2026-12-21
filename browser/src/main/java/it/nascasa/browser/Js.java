package it.nascasa.browser;

/** Piccoli script iniettati nelle pagine (separati cosi' si possono provare in un browser vero). */
final class Js {
    private Js() {}

    /** Scrive del testo nel campo selezionato (input, textarea o campo modificabile). */
    static String insertText(String text) {
        return "(function(t){var e=document.activeElement;"
                + "while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;if(!e)return;"
                + "if(e.isContentEditable){document.execCommand('insertText',false,t);return}"
                + "if(e.tagName==='INPUT'||e.tagName==='TEXTAREA'){var s=e.selectionStart==null?e.value.length:e.selectionStart,"
                + "n=e.selectionEnd==null?s:e.selectionEnd,v=e.value,"
                + "set=Object.getOwnPropertyDescriptor(Object.getPrototypeOf(e),'value').set;"
                + "set.call(e,v.slice(0,s)+t+v.slice(n));try{e.selectionStart=e.selectionEnd=s+t.length}catch(x){}"
                + "e.dispatchEvent(new InputEvent('input',{bubbles:true,data:t,inputType:'insertText'}))}})("
                + quote(text) + ")";
    }

    /** Cancella `del` caratteri prima del cursore e poi scrive `text`. Restituisce true se ha trovato un campo di testo. */
    static String edit(int del, String text) {
        return "(function(d,t){var e=document.activeElement;"
                + "while(e&&e.shadowRoot&&e.shadowRoot.activeElement)e=e.shadowRoot.activeElement;if(!e)return false;"
                + "if(e.isContentEditable){for(var i=0;i<d;i++)document.execCommand('delete');if(t)document.execCommand('insertText',false,t);return true}"
                + "if(e.tagName!=='INPUT'&&e.tagName!=='TEXTAREA')return false;"
                + "var v=e.value,n=e.selectionEnd==null?v.length:e.selectionEnd,s=e.selectionStart==null?n:e.selectionStart;"
                + "var a=(s!==n)?s:Math.max(0,s-d);"
                + "var set=Object.getOwnPropertyDescriptor(Object.getPrototypeOf(e),'value').set;"
                + "set.call(e,v.slice(0,a)+t+v.slice(n));try{e.selectionStart=e.selectionEnd=a+t.length}catch(x){}"
                + "e.dispatchEvent(new InputEvent('input',{bubbles:true,data:t||null,inputType:t?'insertText':'deleteContentBackward'}));return true"
                + "})(" + del + "," + quote(text) + ")";
    }

    /** Larghezza "virtuale" della pagina: piu' e' piccola, piu' tutto appare grande (come lo zoom del browser, ma senza rompere vh). */
    static String viewport(int width) {
        return "(function(w){var m=document.querySelector('meta[name=viewport]');"
                + "if(!m){m=document.createElement('meta');m.name='viewport';(document.head||document.documentElement).appendChild(m)}"
                + "var c='width='+w+',user-scalable=no';if(m.content!==c)m.content=c})(" + width + ")";
    }

    /** Scorre il riquadro sotto il puntatore (o la pagina). x,y in pixel della vista, W = larghezza della vista. */
    static String scroll(float x, float y, float dx, float dy, float viewW) {
        return "(function(x,y,dx,dy,W){var vv=window.visualViewport,vw=vv?vv.width:innerWidth,k=vw/W;"
                + "var cx=x*k+(vv?vv.offsetLeft:0),cy=y*k+(vv?vv.offsetTop:0);dx*=k;dy*=k;"
                + "var e=document.elementFromPoint(cx,cy);"
                + "while(e&&e!==document.body&&e!==document.documentElement){var cs=getComputedStyle(e);"
                + "if(/(auto|scroll)/.test(cs.overflowY)&&e.scrollHeight>e.clientHeight+2&&"
                + "((dy>0&&e.scrollTop+e.clientHeight<e.scrollHeight-1)||(dy<0&&e.scrollTop>0))){e.scrollBy(dx,dy);return}"
                + "e=e.parentElement}window.scrollBy(dx,dy)})(" + x + "," + y + "," + dx + "," + dy + "," + viewW + ")";
    }

    /** Il testo come stringa JavaScript sicura (niente iniezioni). */
    static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '<': b.append("\\u003c"); break;
                case '\u2028': b.append("\\u2028"); break;
                case '\u2029': b.append("\\u2029"); break;
                default:
                    if (c < 32) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.append('"').toString();
    }
}
