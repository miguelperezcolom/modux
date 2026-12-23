package ${project.packageName}.${module.slug}.infra.in.soap;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.ws.wsdl.wsdl11.DefaultWsdl11Definition;
import org.springframework.xml.xsd.SimpleXsdSchema;

/** The WSDL of ${javaComment(module.name)}, at /ws/${javaComment(module.slug)}.wsdl: built from its schema (each Request/Response pair, an operation). */
@Configuration
public class ${module.slug?cap_first}SoapConfig {

    /** Its schema (a bean: Spring-WS reads its target namespace once it is initialised). */
    @Bean
    public SimpleXsdSchema ${module.slug}Schema() {
        return new SimpleXsdSchema(new ClassPathResource("soap/${jstr(module.slug)}.xsd"));
    }

    @Bean(name = "${jstr(module.slug)}")
    public DefaultWsdl11Definition ${module.slug}Wsdl() {
        var definition = new DefaultWsdl11Definition();
        definition.setPortTypeName("${jstr(module.slug?cap_first)}Port");
        definition.setLocationUri("/ws");
        definition.setTargetNamespace("${jstr(soap.namespace)}");
        definition.setSchema(${module.slug}Schema());
        return definition;
    }
}
