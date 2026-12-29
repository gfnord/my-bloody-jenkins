import org.yaml.snakeyaml.Yaml

handler = 'ConfigurationAsCode'
configHandler = evaluate(new File("/usr/share/jenkins/config-handlers/${handler}Config.groovy"))

def testJCasC(){
 	def config = new Yaml().load("""
jenkins:
  systemMessage: "configured by jcasc"
""")
    configHandler.setup(config)
    assert jenkins.model.Jenkins.instance.systemMessage == 'configured by jcasc'
}

testJCasC()