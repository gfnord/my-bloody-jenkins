import org.yaml.snakeyaml.Yaml

handler = 'Creds'
configHandler = evaluate(new File("/usr/share/jenkins/config-handlers/${handler}Config.groovy"))

def assertCred(id, type, closure){
    def globalDomain = com.cloudbees.plugins.credentials.domains.Domain.global()
    def currentCreds = com.cloudbees.plugins.credentials.CredentialsProvider.lookupCredentials(
        type,
        jenkins.model.Jenkins.instance,
        null,
        null
    )
    def cred = currentCreds.find{it.id == id}

    assert cred != null : "Credential ${id} is null"
    if(closure){
        closure(cred)
    }
}

def testCreds(){
    def text = "ABCDEFGE"
    def base64Text = text.bytes.encodeBase64().toString()

	def config = new Yaml().load("""
text-cred:
  type: text
  description: The slace secret token
  text: slack-secret-token
file-cred:
  type: file
  description: This is a file
  secretBytes: QUJDREVG
  fileName: myFile
userpass-cred:
  type: userpass
  username: user
  password: password1234
  description: userpass description
ssh-key-as-text:
  type: sshkey
  description: git-ssh-key
  username: user
  passphrase: password1234
  privatekey: ${text}
ssh-key-as-base64:
  type: sshkey
  description: git-ssh-key
  username: user
  passphrase: password1234
  base64: ${base64Text}
ssh-key-fileOnMaster:
  type: sshkey
  description: git-ssh-key
  username: user
  passphrase: password1234
  fileOnMaster: '/root/.ssh/id_rsa'

dymamic-username-password:
  type: usernamepassword
  username: 'username-dynamic'
  description: 'description'
  password: 'password'

dynamic-class-name:
  type: com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl
  username: 'username-class'
  description: 'by class name'
  password: 'password'

unknown-type:
  type: gitlab-api-token
  text: ignored
""")

    configHandler.setup(config)

    assertCred("text-cred", org.jenkinsci.plugins.plaincredentials.impl.StringCredentialsImpl){
        assert it.description == "The slace secret token"
        assert it.secret.toString() == "slack-secret-token"
    }
    assertCred("file-cred", org.jenkinsci.plugins.plaincredentials.impl.FileCredentialsImpl){
        assert it.description == "This is a file"
        assert it.secretBytes.plainData.encodeBase64().toString() == "QUJDREVG"
        assert it.fileName == "myFile"
    }
    assertCred("userpass-cred", com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl){
        assert it.description == "userpass description"
        assert it.username == "user"
        assert it.password.toString() == "password1234"
    }
    assertCred("ssh-key-as-text", com.cloudbees.jenkins.plugins.sshcredentials.impl.BasicSSHUserPrivateKey){
        assert it.description == "git-ssh-key"
        assert it.username == "user"
        assert it.passphrase.toString() == "password1234"
        assert it.privateKey.trim() == text.trim()
    }
    assertCred("ssh-key-as-base64", com.cloudbees.jenkins.plugins.sshcredentials.impl.BasicSSHUserPrivateKey){
        assert it.description == "git-ssh-key"
        assert it.username == "user"
        assert it.passphrase.toString() == "password1234"
        assert it.privateKey.trim() == text.trim()
    }
    assertCred("ssh-key-fileOnMaster", com.cloudbees.jenkins.plugins.sshcredentials.impl.BasicSSHUserPrivateKey){
        assert it.description == "git-ssh-key"
        assert it.username == "user"
        assert it.passphrase.toString() == "password1234"
        assert it.privateKeySource.privateKeyFile == '/root/.ssh/id_rsa'
    }
    assertCred('dymamic-username-password', com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl){
        assert it.description == "description"
        assert it.username == "username-dynamic"
        assert it.password.toString() == "password"
    }
    assertCred("dynamic-class-name", com.cloudbees.plugins.credentials.impl.UsernamePasswordCredentialsImpl){
        assert it.description == "by class name"
        assert it.username == "username-class"
    }
}
testCreds()
