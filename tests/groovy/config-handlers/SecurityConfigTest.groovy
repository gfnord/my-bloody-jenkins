import org.yaml.snakeyaml.Yaml
import hudson.util.Secret

handler = 'Security'
configHandler = evaluate(new File("/usr/share/jenkins/config-handlers/${handler}Config.groovy"))

def testAuthorizationStrategy(){
	def config = new Yaml().load("""
permissions:
  authenticated:
    - hudson.model.Hudson.Read
    - hudson.model.Item.Read
    - hudson.model.Item.Discover
    - hudson.model.Item.Cancel
  junior-developers:
    - hudson.model.Item.Read
"""
    )
    def strategy = configHandler.createAuthorizationStrategy(config, 'admin')
    assert strategy instanceof hudson.security.ProjectMatrixAuthorizationStrategy
    def grantedPermissions = strategy.grantedPermissions
    assert grantedPermissions[hudson.security.Permission.fromId('hudson.model.Hudson.Read')] == (['authenticated'] as Set)
    assert grantedPermissions[hudson.security.Permission.fromId('hudson.model.Item.Read')] == (['authenticated', 'junior-developers'] as Set)
    assert grantedPermissions[hudson.security.Permission.fromId('hudson.model.Item.Discover')] == (['authenticated'] as Set)
    assert grantedPermissions[hudson.security.Permission.fromId('hudson.model.Item.Cancel')] == (['authenticated'] as Set)
    assert grantedPermissions[hudson.security.Permission.fromId('hudson.model.Hudson.Administer')] == (['admin'] as Set)
}

def testUnsecureAuthorizationStrategy(){
	def config = new Yaml().load("""
unsecureStrategy: true
"""
    )
    def strategy = configHandler.createAuthorizationStrategy(config, 'admin')
    assert strategy instanceof hudson.security.AuthorizationStrategy$Unsecured
}

def testSecurityOptions(){
    def config = new Yaml().load("""
preventCSRF: false
disableRememberMe: true
sshdEnabled: true
"""
    )
    configHandler.setupSecurityOptions(config)
    assert !jenkins.model.Jenkins.instance.crumbIssuer
    assert jenkins.model.Jenkins.instance.disableRememberMe
    assert org.jenkinsci.main.modules.sshd.SSHD.get().port == 16022

    configHandler.setupSecurityOptions(null)
    assert jenkins.model.Jenkins.instance.crumbIssuer && jenkins.model.Jenkins.instance.crumbIssuer.excludeClientIPFromCrumb
    assert !jenkins.model.Jenkins.instance.disableRememberMe
    assert org.jenkinsci.main.modules.sshd.SSHD.get().port == -1

 }

 def testJenkinsDatabase(){
    def config = new Yaml().load("""
adminUser: admin
adminPassword: admin
"""
    )
    def realm = configHandler.setupJenkinsDatabase(config)
    assert (realm instanceof hudson.security.HudsonPrivateSecurityRealm)
    assert hudson.model.User.all.size() == 2 //SYSTEM is created by default
 }


 def testJenkinsDatabaseUsers(){
    def config = new Yaml().load("""
adminUser: admin
adminPassword: admin
users:
  - id: user1
    password: user1pass
"""
    )
    def realm = configHandler.setupJenkinsDatabase(config)
    assert (realm instanceof hudson.security.HudsonPrivateSecurityRealm)
    assert hudson.model.User.get('user1', false) != null
 }

def testPlainTextMarkupFormatter(){
    def config = new Yaml().load("""
markupFormatter: plainText
"""
    )
    configHandler.setupSecurityOptions(config)
    assert jenkins.model.Jenkins.instance.markupFormatter instanceof hudson.markup.EscapedMarkupFormatter
}

def testSafeHtmlMarkupFormatter(){
    def config = new Yaml().load("""
markupFormatter: safeHtml
"""
    )
    configHandler.setupSecurityOptions(config)
    assert jenkins.model.Jenkins.instance.markupFormatter instanceof hudson.markup.RawHtmlMarkupFormatter
}

def testRawHtmlMarkupFormatter(){
    def config = new Yaml().load("""
markupFormatter:
  rawHtmlMarkupFormatter:
"""
    )
    configHandler.setupSecurityOptions(config)
    assert jenkins.model.Jenkins.instance.markupFormatter instanceof hudson.markup.RawHtmlMarkupFormatter
    assert !jenkins.model.Jenkins.instance.markupFormatter.disableSyntaxHighlighting
}

def testRawHtmlMarkupFormatterWithDisableSyntaxHighlighting(){
    def config = new Yaml().load("""
markupFormatter:
  rawHtmlMarkupFormatter:
    disableSyntaxHighlighting: true
"""
    )
    configHandler.setupSecurityOptions(config)
    assert jenkins.model.Jenkins.instance.markupFormatter instanceof hudson.markup.RawHtmlMarkupFormatter
    assert jenkins.model.Jenkins.instance.markupFormatter.disableSyntaxHighlighting
}

testAuthorizationStrategy()
testUnsecureAuthorizationStrategy()
testSecurityOptions()
testJenkinsDatabase()
testJenkinsDatabaseUsers()
testPlainTextMarkupFormatter()
testSafeHtmlMarkupFormatter()
testRawHtmlMarkupFormatter()
testRawHtmlMarkupFormatterWithDisableSyntaxHighlighting()
