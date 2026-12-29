package james;

import org.w3c.dom.*;
import java.nio.file.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.*;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import static james.Tools.*;

final class Manifests {
    static Document parse(Path xml)throws Exception{
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance(); f.setNamespaceAware(true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        f.setFeature("http://xml.org/sax/features/external-general-entities",false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        return f.newDocumentBuilder().parse(xml.toFile());
    }
    static void save(Document d,Path file)throws Exception{
        TransformerFactory factory=TransformerFactory.newInstance();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,""); factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET,"");
        Transformer writer=factory.newTransformer();
        writer.setOutputProperty(OutputKeys.ENCODING,"UTF-8");
        writer.transform(new DOMSource(d),new StreamResult(file.toFile()));
    }
    static void attr(Element e,String key,String value){e.setAttributeNS(ANDROID,"android:"+key,value);}
    static String attr(Element e,String key){return e.getAttributeNS(ANDROID,key);}
    static Element first(Element parent,String tag) {return (Element)parent.getElementsByTagName(tag).item(0);}
    static int inject(Path file,Project.Kind backend,int sdk)throws Exception{
        Document d=parse(file);
        Element root=d.getDocumentElement();
        check(root.getTagName().equals("manifest"),"Invalid Android manifest");
        String pkg=root.getAttribute("package");
        int min=26;
        if(backend==Project.Kind.SDK) {
            check(pkg.matches("[a-zA-Z][\\w]*(?:\\.[a-zA-Z][\\w]*)+"),"The SDK backend needs a package identifier in AndroidManifest.xml.");
            Element uses=first(root,"uses-sdk");
            check(uses!=null,"Add uses-sdk with minSdkVersion 26 or later to the manifest.");
            min=Integer.parseInt(attr(uses,"minSdkVersion"));
            check(min>=26 && min<=sdk,"Use a minSdkVersion between 26 and "+sdk+".");
            if(!attr(uses,"targetSdkVersion").isBlank())check(Integer.parseInt(attr(uses,"targetSdkVersion"))<=sdk,"The target SDK exceeds compileSdk.");
        }
        Element app=first(root,"application");
        if(app==null){app=d.createElement("application");root.appendChild(app);}
        check(!"true".equals(attr(app,"debuggable")),"Debuggable applications cannot be signed by James.");
        check(!"true".equals(attr(app,"testOnly")),"Remove android:testOnly from the release manifest.");
        check(!"false".equals(attr(app,"hasCode")),"The runtime requires DEX code.");
        if(backend==Project.Kind.SDK)attr(app,"debuggable","false");
        else app.removeAttributeNS(ANDROID,"debuggable");
        Element provider=d.createElement("provider");
        attr(provider,"name",GUARD);
        String authority=backend==Project.Kind.GRADLE || pkg.isEmpty()?"$"+"{applicationId}":pkg;
        attr(provider,"authorities",authority+".james.integrity");
        attr(provider,"exported","false");attr(provider,"initOrder","90");
        app.appendChild(provider);
        save(d,file);
        return min;
    }
}
